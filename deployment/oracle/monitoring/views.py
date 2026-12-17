"""Render named SigNoz v6 dashboards and v2alpha1 rules from staging templates."""
from copy import deepcopy
import json
import sys
import uuid

HOST = [
    ("CPU and load", [
        ("cpu_pct", "CPU busy · % of host", "100% uses both vCPUs"),
        ("load1", "Load average · 1 min"), ("load5", "Load average · 5 min"), ("load15", "Load average · 15 min")]),
    ("Memory and disk space", [
        ("available_mib", "Available memory · MiB"), ("used_mib", "Used memory · MiB"),
        ("swap_mib", "Swap used · MiB"), ("disk_pct", "Root filesystem used · %"),
        ("disk_free_gib", "Root filesystem free · GiB"), ("cores", "Logical CPUs")]),
    ("Disk and network throughput", [
        ("read_kib_s", "Disk reads · KiB/s"), ("write_kib_s", "Disk writes · KiB/s"),
        ("rx_kib_s", "Network in · KiB/s"), ("tx_kib_s", "Network out · KiB/s")])]
CONTAINERS = [
    ("Compute", [
        ("cpu_pct", "CPU · % of one core", "100% = one vCPU, 200% = the entire host"),
        ("cores", "CPU ceiling · cores", "Shared services show host capacity, not a reservation"),
        ("throttled_ms_s", "CPU throttling · ms/s"),
        ("up", "Service ready · 1 = yes", "Docker health when defined, otherwise running state")]),
    ("Working set and limits", [
        ("used_mib", "RAM working set · MiB", "Cgroup memory minus inactive file cache"),
        ("memory_pct", "RAM · % of configured limit", "Only containers with finite limits"),
        ("limit_mib", "Configured RAM limit · MiB", "Only containers with finite limits"),
        ("oom", "OOM detected · 1 = yes", "Docker OOM in the past minute or new cgroup OOM kill"),
        ("restarts", "Automatic restarts", "Resets on replacement")]),
    ("Disk and network throughput", [
        ("read_kib_s", "Disk reads · KiB/s"), ("write_kib_s", "Disk writes · KiB/s"),
        ("rx_kib_s", "Network in · KiB/s"), ("tx_kib_s", "Network out · KiB/s")])]
JVM = [
    ("Heap and non-heap", [
        ("jvm.memory.used", "Used · bytes", "heap", "jvm.memory.pool.name"),
        ("jvm.memory.used", "Used · bytes", "non_heap", "jvm.memory.pool.name"),
        ("jvm.memory.committed", "Committed · bytes", "", "jvm.memory.type"),
        ("jvm.memory.limit", "Pool limits · bytes", "", "jvm.memory.pool.name")]),
    ("Runtime", [
        ("jvm.cpu.recent_utilization", "Process CPU · fraction of available CPU"),
        ("jvm.thread.count", "Live threads by state", "", "jvm.thread.state"),
        ("jvm.gc.duration.count", "GC collections · per second", "", "jvm.gc.name"),
        ("jvm.gc.duration.bucket", "GC pause P95 · s", "", "jvm.gc.name")]),
    ("HikariCP", [
        ("db.client.connections.usage", "Active and idle connections", "", "state"),
        ("db.client.connections.max", "Max connections"),
        ("db.client.connections.pending_requests", "Waiting borrowers"),
        ("db.client.connections.wait_time.bucket", "Connection wait P95 · ms")])]


def dashboard(title, category, sections, base):
    d = deepcopy(base)
    s = d["spec"]
    template = s["panels"]["availability"]
    s.update(display={"name":title, "description":"Oracle staging · 15 s infrastructure / 30 s JVM"},
             duration="1h", refreshInterval="30s", layouts=[], panels={})
    for heading, charts in sections:
        items = []
        for i, chart in enumerate(charts):
            metric, label, comment, group = (*chart, "", "")[:4]
            jvm = category == "jvm"
            if not jvm:
                metric = "lms.infra." + category + "." + metric
                group = "container" if category == "container" else ""
            panel = deepcopy(template)
            p = panel["spec"]
            service = "lms-api" if jvm else "lms-infra"
            expr = f"service.name = '{service}' AND deployment.environment.name = 'staging'"
            if jvm and comment:
                expr += f" AND jvm.memory.type = '{comment}'"
                label = ("Heap" if comment == "heap" else "Non-heap") + " · used bytes"
            p["display"] = {"name":label, "description":metric if jvm else comment or metric}
            q = p["queries"][0]["spec"]["plugin"]["spec"]["queries"][0]["spec"]
            time_agg, space = "avg", "avg"
            if metric.endswith(".bucket"):
                time_agg, space = "", "p95"
            elif metric.endswith(".count") and "gc." in metric:
                time_agg, space = "rate", "sum"
            elif metric.startswith(("jvm.thread", "jvm.memory", "db.client")):
                space = "sum"
            elif metric.endswith(".oom"):
                time_agg = "max"
            elif metric.endswith(".up"):
                time_agg = "min"
            q["aggregations"][0].update(metricName=metric, timeAggregation=time_agg, spaceAggregation=space)
            q["filter"]["expression"] = expr
            q.update(stepInterval=30 if jvm else 15, legend="" if group else label,
                     groupBy=[dict(fieldContext="attribute",fieldDataType="string",name=group,signal="")] if group else [])
            ref = "p" + str(len(s["panels"]))
            s["panels"][ref] = panel
            items.append(dict(content={"$ref":"#/spec/panels/"+ref},height=7,width=6,x=i%2*6,y=i//2*7))
        s["layouts"].append(dict(kind="Grid",spec=dict(display=dict(collapse=dict(open=True),title=heading),items=items)))
    return d


def alerts():
    for name, metric, minutes, op, target, severity in [
        ("CPU above 85% for 5m","host.cpu_pct",5,"above",85,"warning"),
        ("CPU above 95% for 5m","host.cpu_pct",5,"above",95,"critical"),
        ("RAM above 80% of limit for 5m","container.memory_pct",5,"above",80,"warning"),
        ("RAM above 95% of limit for 1m","container.memory_pct",1,"above",95,"critical"),
        ("Available RAM below 1 GiB for 3m","host.available_mib",3,"below",1024,"critical"),
        ("Root disk above 80% for 5m","host.disk_pct",5,"above",80,"warning"),
        ("Container unavailable for 1m","container.up",1,"below",1,"critical"),
        ("Container OOM","container.oom",1,"above",0,"critical"),
        ("Monitoring data missing for 2m","host.available_mib",2,"above",0,"critical")]:
        selector = '{"lms.infra.'+metric+'","service.name"="lms-infra"}['+str(minutes)+'m]'
        fn = "min_over_time" if op == "above" else "max_over_time"
        if "OOM" in name:
            fn = "max_over_time"
        elif "missing" in name:
            fn = "absent_over_time"
        expr = f"{fn}({selector})"
        if "OOM" not in name and "missing" not in name:
            expr += f" and (count_over_time({selector}) >= {minutes*3})"
        yield name, expr, op, target, severity


def record(kind, title, data):
    uid = uuid.uuid5(uuid.NAMESPACE_URL, "oracle-lms-infra/"+kind+"/"+title)
    print(json.dumps(dict(kind=kind, id=str(uid), data=data)))


if __name__ == "__main__":
    base, alert = [json.loads(line) for line in sys.stdin]
    for title, category, rows in [("Oracle Infrastructure","host",HOST),
                                  ("Container Resources","container",CONTAINERS),
                                  ("JVM Backend","jvm",JVM)]:
        record("dashboard",title,dashboard(title,category,rows,base))
    for title, expr, op, target, severity in alerts():
        rule = deepcopy(alert)
        rule["alert"] = "[Oracle] " + title
        rule["labels"] = {"severity":severity}
        rule["evaluation"]["spec"].update(evalWindow="1m0s",frequency="1m")
        rule["condition"]["thresholds"]["spec"][0].update(name=severity,target=target,op=op,channels=[])
        rule["condition"]["compositeQuery"]["queries"][0]["spec"]["query"] = expr
        rule["annotations"] = {"summary":rule["alert"],"description":"Inspect Oracle Infrastructure and Container Resources in SigNoz."}
        record("rule", title, rule)
