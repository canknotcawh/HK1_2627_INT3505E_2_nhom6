import time
import unittest
from threading import Lock, Thread
from uuid import uuid4

from worker import Supervisor


def block(_args, _models, report, _deadline):
    report("LIGHTGLUE")
    time.sleep(30)


def respond(args, _models, report, _deadline):
    report("ALIGNMENT")
    return {"value": args}


class SupervisorTest(unittest.TestCase):
    def test_cancellation_kills_running_process_and_next_request_restarts_it(self):
        supervisor = Supervisor(Lock())
        analysis_id = str(uuid4())
        output = []
        thread = Thread(target=lambda: output.append(supervisor.run(analysis_id, 12, block, None)))
        try:
            thread.start()
            deadline = time.monotonic() + 8
            while supervisor.status(analysis_id)["stage"] != "LIGHTGLUE":
                self.assertLess(time.monotonic(), deadline)
                time.sleep(.02)
            supervisor.cancel(analysis_id)
            thread.join(timeout=3)
            self.assertFalse(thread.is_alive())
            self.assertEqual(409, output[0][0])
            self.assertEqual("LIGHTGLUE", output[0][1]["stage"])
            self.assertIsNone(supervisor.process)
            self.assertEqual((200, {"value": 1}), supervisor.run(str(uuid4()), 8, respond, 1))
        finally:
            if thread.is_alive():
                supervisor.cancel(analysis_id)
                thread.join(timeout=3)
            supervisor.stop()

    def test_timeout_during_a_native_or_blocking_stage_has_no_running_process(self):
        supervisor = Supervisor(Lock())
        try:
            self.assertEqual(200, supervisor.run(str(uuid4()), 8, respond, 1)[0])
            status, payload = supervisor.run(str(uuid4()), .5, block, None)
            self.assertEqual(504, status)
            self.assertEqual(("TIMEOUT", "LIGHTGLUE"), (payload["code"], payload["stage"]))
            self.assertIsNone(supervisor.process)
        finally:
            supervisor.stop()
