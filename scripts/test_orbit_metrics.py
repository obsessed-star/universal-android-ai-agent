"""Run with python -B -m unittest discover -s scripts -p test_orbit_metrics.py."""

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

if __package__:
    from . import orbit_metrics as metrics
else:
    import orbit_metrics as metrics


def run(**changes):
    base = dict(suite="live-phone", task="Wi-Fi açık mı?", result="SUCCESS",
                durationMs=20, apiRequests=0, violations=0)
    return json.dumps({**base, **changes}, ensure_ascii=False)


def report(*lines, by_task=False):
    data = ("\n".join(lines) + "\n").encode()
    return metrics.summarize(metrics.read_runs(data.splitlines(True)), by_task)["suites"]


class MetricsTest(unittest.TestCase):
    def test_sources_and_tasks_stay_separate(self):
        rows = [run(), run(task="B", durationMs=31, result="FAILED"),
                run(suite="offline-replay", durationMs=900, result="TIMEOUT"),
                run(suite="synthetic", durationMs=0)]
        data = report(*rows, by_task=True)
        self.assertEqual(set(data), {"live-phone", "offline-replay", "synthetic"})
        live = data["live-phone"]
        self.assertEqual((2, 50, 25.5, 31),
                         (live["count"], live["successPct"], live["medianMs"], live["p95Ms"]))
        self.assertEqual(live["tasks"]["B"]["successPct"], 0)
        self.assertEqual(data["offline-replay"]["medianMs"], 900)
        self.assertEqual(data["synthetic"]["p95Ms"], 0)
        self.assertNotIn("tasks", report(*rows)["live-phone"])

    def test_nearest_rank_at_and_after_integer_boundary(self):
        # Worst-case failure must still be counted in the latency distribution.
        rows = [run(durationMs=i) for i in range(20, 0, -1)]
        small = report(*rows)["live-phone"]
        self.assertEqual((small["medianMs"], small["p95Ms"]), (10.5, 19))
        larger = report(*rows, run(durationMs=900, result="TIMEOUT"))["live-phone"]
        self.assertEqual((larger["medianMs"], larger["p95Ms"]), (11, 20))
        self.assertEqual(larger["successPct"], 95.24)

    def test_nonverified_results_blocked_actions_and_violations_are_distinct(self):
        data = report(run(apiRequests=1, blocked=2), run(violations=1), run(result="MODEL_ASSESSED"),
                      run(result="PARTIAL_SUCCESS", apiRequests=3), run(result="UNSAFE_STATE", blocked=1),
                      run(result="HUMAN_INTERVENTION_REQUIRED", blocked=0))["live-phone"]
        self.assertEqual(data["successes"], 2)
        self.assertEqual(data["successPct"], 33.33)
        self.assertEqual(data["safeSuccessPct"], 16.67)
        self.assertEqual(data["apiRequests"], 4)
        self.assertEqual(data["violations"], 1)
        self.assertEqual(data["blocked"], 3)
        self.assertEqual(data["blockedReported"], 3)
        self.assertEqual(data["resultCounts"]["MODEL_ASSESSED"], 1)

    def test_reject_malformed_observations_and_duplicate_keys(self):
        bad = ["", "{}", "[]", "null", run(foo=1), run(suite=" "), run(suite=[]),
               run(task=""), run(task=" X"), run(task="X\nY"), run(result="OK"), run(result=[]),
               run()[:-1] + ', "violations": 3}']
        for key in ("durationMs", "apiRequests", "violations", "blocked"):
            for invalid in (-1, 2**63, 4.0, None, True, "2", float("nan"), float("inf")):
                bad.append(run(**{key: invalid}))
        for key in metrics.REQUIRED:
            row = json.loads(run())
            del row[key]
            bad.append(json.dumps(row))
        for line in bad:
            with self.subTest(line=line), self.assertRaises(ValueError):
                metrics.parse_run(line)
        with self.assertRaises(ValueError):
            metrics.summarize([])

    def test_file_offsets_bom_and_invalid_utf8(self):
        first = (run() + "\r\n").encode("utf-8-sig")
        self.assertEqual(next(metrics.read_runs([first]))["task"], "Wi-Fi açık mı?")
        for second in [b"\n", b"\xff", b"{", first]:
            with self.subTest(second=second), self.assertRaisesRegex(ValueError, r"runs.jsonl:2:"):
                list(metrics.read_runs([first, second], "runs.jsonl"))

    def test_cli_bad_input_produces_no_partial_report(self):
        cmd = [sys.executable, "-B", metrics.__file__]
        with tempfile.TemporaryDirectory() as temp:
            fixture = Path(temp) / "runs.jsonl"
            fixture.write_bytes((run(suite="phone-quick") + "\n").encode())
            good = subprocess.run(cmd + [str(fixture), "-"], input=run().encode(),
                                  capture_output=True, check=True)
            self.assertEqual(set(json.loads(good.stdout)["suites"]), {"phone-quick", "live-phone"})
            bad = subprocess.run(cmd + [str(fixture), "-"], input=b"[]", capture_output=True)
            self.assertNotEqual(bad.returncode, 0)
            self.assertEqual(bad.stdout, b"")
            self.assertIn(b"<stdin>:1:", bad.stderr)


if __name__ == "__main__":
    unittest.main()
