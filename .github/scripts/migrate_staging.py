"""Back up Neon before running pending migrations from the tested commit."""
import datetime
import json
import os
import subprocess
import time
import urllib.parse
import urllib.request

PROJECT = "dawn-forest-77397207"
BRANCH = "br-misty-mouse-biirora1"


def neon(path, body=None):
    request = urllib.request.Request(
        f"https://console.neon.tech/api/v2/projects/{PROJECT}/{path}",
        data=json.dumps(body).encode() if body else None,
        headers={"Authorization": "Bearer " + os.environ["NEON_STAGING_API_KEY"],
                 "Content-Type": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def backup():
    name = f"before-{os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}"
    expiry = datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(days=2)
    branch = neon("branches", {"branch": {
        "parent_id": BRANCH, "name": name, "expires_at": expiry.isoformat()
    }})["branch"]
    for _ in range(60):
        if branch["current_state"] == "ready" and branch["parent_id"] == BRANCH:
            print("Backup ready:", name, flush=True)
            return
        time.sleep(3)
        branch = neon("branches/" + branch["id"])["branch"]
    raise RuntimeError("Backup not ready. Migration cancelled.")


def main():
    uri = neon(f"connection_uri?branch_id={BRANCH}&database_name=lms&role_name=lms_owner&pooled=false")["uri"]
    db = urllib.parse.urlsplit(uri)
    if not db.hostname.endswith(".neon.tech") or db.path != "/lms" or db.username != "lms_owner":
        raise RuntimeError("Unexpected staging connection")
    jdbc = (f"jdbc:postgresql://{db.hostname}:5432/lms?sslmode=verify-full"
            "&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory&connectTimeout=15")
    password = urllib.parse.unquote(db.password)
    print("::add-mask::" + password, flush=True)
    command = ["java", "-cp", os.environ["MIGRATION_LIBS"] + "/*", ".github/scripts/StagingMigration.java"]
    options = dict(input=f"{jdbc}\n{db.username}\n{password}\n", text=True,
                   env={k: v for k, v in os.environ.items() if k != "NEON_STAGING_API_KEY"})
    check = subprocess.run(command + ["check"], **options)
    if check.returncode == 10:
        backup()
        subprocess.run(command + ["migrate"], check=True, **options)
    else:
        check.check_returncode()


if __name__ == "__main__":
    main()
