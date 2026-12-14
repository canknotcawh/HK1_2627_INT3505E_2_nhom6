import importlib.util
import os
from pathlib import Path
import subprocess
import unittest
from unittest.mock import patch

script = Path(__file__).resolve().parents[3] / ".github/scripts/migrate_staging.py"
spec = importlib.util.spec_from_file_location("migrate_staging", script)
migration = importlib.util.module_from_spec(spec)
spec.loader.exec_module(migration)


@patch.dict(os.environ, MIGRATION_LIBS="/tmp/libs", GITHUB_RUN_ID="42", GITHUB_RUN_ATTEMPT="1")
class StagingMigrationTest(unittest.TestCase):
    def run_check(self, status, backup_error=None):
        events = []

        def neon(path, body=None):
            if path.startswith("connection_uri?"):
                return {"uri": "postgres://lms_owner:fake@example.neon.tech/lms"}
            events.append("backup")
            self.assertEqual(body["branch"]["parent_id"], migration.BRANCH)
            if backup_error:
                raise backup_error
            return {"branch": {"current_state": "ready", "parent_id": migration.BRANCH}}

        def java(command, **kwargs):
            self.assertNotIn("NEON_STAGING_API_KEY", kwargs["env"])
            events.append(command[-1])
            return subprocess.CompletedProcess(command, status if command[-1] == "check" else 0)

        self.events = events
        with patch.object(migration, "neon", neon), patch.object(subprocess, "run", java):
            migration.main()

    def test_no_pending_migrations(self):
        self.run_check(0)
        self.assertEqual(self.events, ["check"])

    def test_backup_precedes_migration(self):
        self.run_check(10)
        self.assertEqual(self.events, ["check", "backup", "migrate"])

    def test_failed_backup_stops_migration(self):
        with self.assertRaises(TimeoutError):
            self.run_check(10, TimeoutError())
        self.assertEqual(self.events, ["check", "backup"])

    def test_failed_validation_stops_migration(self):
        with self.assertRaises(subprocess.CalledProcessError):
            self.run_check(1)
        self.assertEqual(self.events, ["check"])
