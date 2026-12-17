"""Sample host and Docker cgroup v2 counters. Export only numeric values and allowlisted names."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
import urllib.request
from collections import defaultdict

NAMES = ("lms-oracle-lms-api-1 lms-oracle-ai-leak-1 lms-oracle-page-matching-1 "
         "lms-oracle-collector-1 signoz-ingester-1 signoz-telemetrystore-clickhouse-0-0 "
         "signoz-metastore-postgres-0 signoz-telemetrykeeper-clickhousekeeper-0 signoz-signoz-0").split()
ROOT = Path("/run/lms-infra")
MIB = 1024 ** 2


def metadata():
    # Only this short, local step uses the host Docker client. Never read container env.
    fmt = ("{{.Name}} {{.Id}} {{.State.Pid}} {{.RestartCount}} {{.State.Status}} "
           "{{if index .State \"Health\"}}{{.State.Health.Status}}{{else}}none{{end}} {{.State.OOMKilled}}")
    result = subprocess.run(["/usr/bin/docker", "inspect", "--type", "container", "--format", fmt,
                             *NAMES], capture_output=True, text=True, timeout=6)
    if not result.stdout.strip():
        raise RuntimeError("Docker metadata unavailable")
    end = int(time.time())
    events = subprocess.run(["/usr/bin/docker", "events", "--since", str(end - 60),
                             "--until", str(end), "--filter", "event=oom", "--format",
                             "{{.Actor.Attributes.name}}"], capture_output=True, text=True,
                            timeout=4, check=True)
    Path("/run/lms-infra-containers").write_text(result.stdout)
    Path("/run/lms-infra-oom").write_text(events.stdout)


def kv(path):
    return {line.split()[0].rstrip(":"): int(line.split()[1]) for line in Path(path).read_text().splitlines()}


def network(path, host=False):
    rx = tx = 0
    for line in Path(path).read_text().splitlines()[2:]:
        dev, counters = line.strip().split(":")
        if dev == "lo" or (host and not Path("/sys/class/net", dev, "device").exists()):
            continue
        v = counters.split()
        rx += int(v[0])
        tx += int(v[8])
    return rx, tx


def labels(d):
    return [{"key": k, "value": {"stringValue": v}} for k, v in d.items()]


def run():
    state = ROOT / "previous"
    before = json.loads(state.read_text()) if state.exists() else {}
    now = time.monotonic()
    dt = now - before.get("time", now)
    snapshot = {"time": now}
    stamp = str(time.time_ns())
    metrics = defaultdict(list)

    def emit(name, value, container=None):
        attrs = {"container": container} if container else {}
        metrics["lms.infra." + name].append(dict(attributes=labels(attrs), timeUnixNano=stamp,
                                                  asDouble=float(value)))

    def rate(name, total, container=None, factor=1):
        key = (container or "") + name
        snapshot[key] = total
        if key in before and dt > 0 and total >= before[key]:
            emit(name, (total - before[key]) * factor / dt, container)

    m = kv("/proc/meminfo")
    cpu = list(map(int, Path("/proc/stat").read_text().splitlines()[0].split()[1:9]))
    snapshot["ticks"] = sum(cpu)
    snapshot["busy"] = sum(cpu) - cpu[3] - cpu[4]
    if snapshot["ticks"] > before.get("ticks", snapshot["ticks"]):
        emit("host.cpu_pct", 100 * (snapshot["busy"] - before["busy"]) / (snapshot["ticks"] - before["ticks"]))
    emit("host.cores", os.cpu_count())
    emit("host.available_mib", m["MemAvailable"] / 1024)
    emit("host.used_mib", (m["MemTotal"] - m["MemAvailable"]) / 1024)
    emit("host.swap_mib", (m["SwapTotal"] - m["SwapFree"]) / 1024)
    for period, value in zip((1, 5, 15), os.getloadavg()):
        emit("host.load" + str(period), value)
    disk = shutil.disk_usage("/")
    emit("host.disk_pct", 100 * disk.used / (disk.used + disk.free))
    emit("host.disk_free_gib", disk.free / 1024**3)
    dev = Path("/sys/dev/block/%d:%d" % (os.major(os.stat("/").st_dev), os.minor(os.stat("/").st_dev)))
    sectors = (dev / "stat").read_text().split()
    for name, i in (("read", 2), ("write", 6)):
        rate("host." + name + "_kib_s", int(sectors[i]), factor=0.5)
    for key, n in zip(("rx", "tx"), network("/proc/net/dev", True)):
        rate("host." + key + "_kib_s", n, factor=1 / 1024)
    rows = {a[0].strip("/"): a[1:] for a in map(str.split, Path("/run/lms-infra-containers").read_text().splitlines())}
    recent = set(Path("/run/lms-infra-oom").read_text().splitlines())
    for name in NAMES:
        if name not in rows:
            emit("container.oom", int(name in recent), name)
            emit("container.up", 0, name)
            continue
        cid, pid, restarts, status, health, killed = rows[name]
        emit("container.up", int(status == "running" and health in ("none", "healthy")), name)
        emit("container.restarts", restarts, name)
        cg = Path("/sys/fs/cgroup/system.slice/docker-" + cid + ".scope")
        if status != "running" or not cg.exists():
            emit("container.oom", int(killed == "true" or name in recent), name)
            continue
        try:
            if before.get(name) != cid:
                for key in list(before):
                    if key.startswith(name):
                        del before[key]
            snapshot[name] = cid
            cpu = kv(cg / "cpu.stat")
            quota, period = (cg / "cpu.max").read_text().split()
            limit = os.cpu_count() if quota == "max" else int(quota) / int(period)
            emit("container.cores", limit, name)
            rate("container.cpu_pct", cpu["usage_usec"], name, 0.0001)
            rate("container.throttled_ms_s", cpu.get("throttled_usec", 0), name, 0.001)
            used = max(0, int((cg / "memory.current").read_text()) - kv(cg / "memory.stat").get("inactive_file", 0))
            maximum = (cg / "memory.max").read_text().strip()
            emit("container.used_mib", used / MIB, name)
            if maximum != "max":
                emit("container.limit_mib", int(maximum) / MIB, name)
                emit("container.memory_pct", used * 100 / int(maximum), name)
            kills = kv(cg / "memory.events")["oom_kill"]
            emit("container.oom", max(int(name in recent), kills - before.get(name + ".kills", 0)), name)
            snapshot[name + ".kills"] = kills
            io = defaultdict(int)
            for line in (cg / "io.stat").read_text().splitlines():
                for pair in line.split()[1:]:
                    k, v = pair.split("=")
                    io[k] += int(v)
            for key, k in (("read", "rbytes"), ("write", "wbytes")):
                rate("container." + key + "_kib_s", io[k], name, 1 / 1024)
            for key, n in zip(("rx", "tx"), network("/proc/" + pid + "/net/dev")):
                rate("container." + key + "_kib_s", n, name, 1 / 1024)
        except FileNotFoundError:
            continue  # A container can be replaced during a scrape.
    resource = labels({"service.name": "lms-infra", "deployment.environment.name": "staging"})
    body = {"resourceMetrics": [{"resource": {"attributes": resource}, "scopeMetrics": [
        {"scope": {"name": "lms-infra"}, "metrics": [
            {"name": k, "gauge": {"dataPoints": v}} for k, v in metrics.items()]}]}]}
    req = urllib.request.Request("http://127.0.0.1:4318/v1/metrics", json.dumps(body).encode(),
                                 {"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=5) as response:
        if json.load(response).get("partialSuccess", {}).get("rejectedDataPoints"):
            raise RuntimeError("Rejected data points")
    state.write_text(json.dumps(snapshot))


if __name__ == "__main__":
    metadata() if sys.argv[1:] == ["metadata"] else run()
