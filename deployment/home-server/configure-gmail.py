"""Configure an installed LMS staging API with Gmail STARTTLS."""
import fcntl
import getpass
import os
from pathlib import Path
import re
import smtplib
import ssl
import subprocess
import sys
import tempfile
import time
from urllib.request import urlopen


def replace(path, data):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as tmp:
        tmp.write(data)
    os.replace(tmp.name, path)


def main(sender):
    if os.geteuid() != 0 or not re.fullmatch(r"[A-Za-z0-9.]+@gmail\.com", sender):
        raise SystemExit("Run as root with a Gmail address")
    os.chdir("/etc/lms-staging")
    state = Path("/var/lib/lms-staging-deploy")
    lock = (state / "deploy.lock").open("a")
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    path = Path(".env.lms-api")
    original = path.read_bytes()
    lines = original.decode().splitlines()
    env = dict(line.split("=", 1) for line in lines if "=" in line)
    password = next((env[k] for k in ("GMAIL_APP_PASSWORD", "GMAIL_PASSWORD", "SPRING_MAIL_PASSWORD", "MAIL_PASSWORD", "SMTP_PASSWORD")
                     if env.get(k)), None) or getpass.getpass("Google app password: ")
    password = password.replace(" ", "")
    if len(password) != 16 or not password.isascii() or not password.isalnum():
        raise SystemExit("Expected a 16-character Google app password")
    with smtplib.SMTP("smtp.gmail.com", 587, timeout=10) as smtp:
        smtp.starttls(context=ssl.create_default_context())
        smtp.login(sender, password)

    settings = dict(MAIL_HOST="smtp.gmail.com", MAIL_PORT="587", MAIL_FROM=sender,
                    SPRING_MAIL_USERNAME=sender, SPRING_MAIL_PASSWORD=password)
    for key, value in dict(AUTH="true", STARTTLS_ENABLE="true", STARTTLS_REQUIRED="true",
                           SSL_CHECKSERVERIDENTITY="true", CONNECTIONTIMEOUT="5000",
                           TIMEOUT="10000", WRITETIMEOUT="10000").items():
        settings["SPRING_MAIL_PROPERTIES_MAIL_SMTP_" + key] = value
    lines = [line for line in lines if line.partition("=")[0] not in settings]
    lines.extend(f"{k}={v}" for k, v in settings.items())
    compose = ["docker", "compose", "-p", "lms-home", "-f", "compose.yaml", "-f", "isolation.yaml"]
    container = subprocess.check_output(compose + ["ps", "-q", "lms-api"], text=True).strip()
    image = subprocess.check_output(["docker", "inspect", "-f", "{{.Image}}", container], text=True).strip()
    with tempfile.NamedTemporaryFile(mode="w", dir=state) as override:
        override.write(f'services:\n  lms-api:\n    image: "{image}"\n')
        override.flush()
        command = compose + ["-f", override.name, "up", "-d", "--no-deps", "--no-build",
                             "--force-recreate", "--pull", "never", "lms-api"]
        try:
            replace(path, ("\n".join(lines) + "\n").encode())
            subprocess.run(command, check=True)
            for _ in range(45):
                time.sleep(2)
                try:
                    with urlopen("http://127.0.0.1:8080/api/v1/public/categories", timeout=3):
                        print("Gmail authentication and API readiness passed")
                        return
                except OSError:
                    continue
            raise SystemExit("API readiness failed")
        except BaseException:
            replace(path, original)
            subprocess.run(command, check=True)
            raise


if __name__ == "__main__":
    main(sys.argv[1])
