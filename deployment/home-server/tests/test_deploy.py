"""Exercise deployment and rollback with fake Docker, never a live server."""
import io
import os
import pathlib
import subprocess
import sys
import tarfile
import tempfile
import unittest


@unittest.skipUnless(sys.platform == "linux", "Deployment helper requires Linux")
class DeployTest(unittest.TestCase):
    def run_deploy(self, failure=""):
        source = pathlib.Path(__file__).resolve().parents[1]
        with tempfile.TemporaryDirectory() as directory:
            root = pathlib.Path(directory)
            incoming = root / "incoming"
            incoming.mkdir()
            app = root / "app"
            app.mkdir()
            (app / "compose.yaml").write_text("services: {}\n")
            (app / ".env.lms-api").write_text("APP_V6_MEMORY_MIB=1024\n")
            sha = "a" * 40
            with tarfile.open(incoming / f"{sha}.tar.gz", "w:gz") as archive:
                for name in ("backend/src/lms/Dockerfile", "backend/src/ai-leak-predictor/Dockerfile",
                             "backend/src/lms/page-matching/Dockerfile"):
                    entry = tarfile.TarInfo(name)
                    entry.mode = 0o644
                    archive.addfile(entry, io.BytesIO())
            script = source.joinpath("deploy-staging.sh").read_text()
            script = script.replace('[[ $EUID == 0 ]]', '[[ true ]]')
            script = script.replace("root=/var/lib/lms-staging-deploy", f"root={root}")
            script = script.replace("app=/srv/home-server/apps/lms-preview-v31/deployment/home-server", f"app={app}")
            script = script.replace("/usr/local/lib/lms-staging-deploy/validate-release.py",
                                    str(source / "validate-release.py"))
            runner = root / "deploy.sh"
            runner.write_text(script)
            binaries = root / "bin"
            binaries.mkdir()
            docker = r'''#!/usr/bin/env bash
echo "$*" >> "$TEST_ROOT/calls"
case " $* " in
  *" ps -q "*) echo container; exit 0;;
  *" inspect "*) echo sha256:old-image; exit 0;;
  *" build "*) [[ $FAILURE != build ]]; exit;;
  *" up -d "*)
    if [[ $FAILURE == up && ! -e $TEST_ROOT/attempted ]]; then
      touch "$TEST_ROOT/attempted"; exit 1
    fi;;
esac
exit 0
'''
            for name, content in {
                "docker": docker,
                "curl": '#!/usr/bin/env bash\n[[ $FAILURE != health ]]\n',
                "sleep": '#!/usr/bin/env bash\nexit 0\n',
            }.items():
                executable = binaries / name
                executable.write_text(content)
                executable.chmod(0o755)
            environment = dict(os.environ, TEST_ROOT=str(root), FAILURE=failure,
                               PATH=f"{binaries}:{os.environ['PATH']}")
            result = subprocess.run(["bash", str(runner), sha], env=environment,
                                    capture_output=True, text=True, timeout=15)
            calls = (root / "calls").read_text()
            override = (root / "current.yaml").read_text() if (root / "current.yaml").exists() else ""
            revision = (root / "revision").read_text().strip() if (root / "revision").exists() else ""
            self.assertEqual("APP_V6_MEMORY_MIB=1024\n", (app / ".env.lms-api").read_text())
            return result, calls, override, revision

    def test_success_records_revision(self):
        result, calls, override, revision = self.run_deploy()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual("a" * 40, revision)
        self.assertIn("lms-staging/lms-api:", override)
        self.assertEqual(1, calls.count(" up -d "))

    def test_failed_build_does_not_replace_containers(self):
        result, calls, override, revision = self.run_deploy("build")
        self.assertNotEqual(0, result.returncode)
        self.assertNotIn(" up -d ", calls)
        self.assertEqual(("", ""), (override, revision))

    def test_failed_health_or_up_restores_all_previous_images(self):
        for failure in ("health", "up"):
            with self.subTest(failure=failure):
                result, calls, override, revision = self.run_deploy(failure)
                self.assertNotEqual(0, result.returncode)
                self.assertEqual(3, override.count("sha256:old-image"))
                self.assertEqual(2, calls.count(" up -d "))
                self.assertEqual("", revision)
