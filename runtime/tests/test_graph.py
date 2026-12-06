import itertools
import json
import subprocess
import sys
import unittest

from acx_graph.__main__ import FLAGS, decide


def payload(phase="DRAFT", **flags):
    return {"version": 1, "phase": phase, **dict.fromkeys(FLAGS, False), **flags}


class TestGraph(unittest.TestCase):
    def test_entry(self):
        self.assertEqual(decide(payload("ENTRY")), {"version": 1, "action": "GENERATE", "reason": None})
        self.assertEqual(decide(payload("ENTRY", arithmeticEligible=True))["action"], "CALCULATE")

    def test_all_draft_flag_combinations(self):
        keys = FLAGS[1:]
        for values in itertools.product((False, True), repeat=len(keys)):
            args = dict(zip(keys, values))
            explicit, adaptive, escalation, budget, invalid, missing, complex_task = values
            with self.subTest(**args):
                if escalation and (explicit or adaptive):
                    with self.assertRaises(ValueError):
                        decide(payload(**args))
                    continue
                issue = next((name for flag, name in zip((budget, invalid, missing, complex_task),
                    ("OUTPUT_BUDGET", "INVALID_OUTPUT", "MISSING_EVIDENCE", "HIGH_COMPLEXITY")) if flag), None)
                expected = (
                    ("ESCALATE", None) if escalation and (budget or invalid or missing) else
                    ("REVIEW", issue if adaptive else None) if explicit or (adaptive and issue) else
                    ("FINISH", None)
                )
                result = decide(payload(**args))
                self.assertEqual((result["action"], result["reason"]), expected)

    def test_contract_and_process(self):
        response = subprocess.run([sys.executable, "-m", "acx_graph"], input=json.dumps(payload("ENTRY")),
                                  capture_output=True, text=True, check=True, timeout=5)
        self.assertEqual(json.loads(response.stdout)["action"], "GENERATE")
        for invalid in [payload(review="true"), dict(payload(), version=True), dict(payload(), prompt="private")]:
            with self.assertRaises(ValueError):
                decide(invalid)
        oversized = subprocess.run([sys.executable, "-m", "acx_graph"], input="x"*4097,
                                  capture_output=True, text=True, timeout=5)
        self.assertEqual(oversized.returncode, 2)
        self.assertEqual(oversized.stdout, "")
