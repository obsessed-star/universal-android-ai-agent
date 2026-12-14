"""Summarize Orbit task JSONL by exact suite name, with no pooled total.

Run python scripts/orbit_metrics.py runs.jsonl [more.jsonl ...] [--by-task].
Use - or omit filenames for UTF-8 standard input. Only --by-task prints task
names, which can be private. One line represents one attempted task, including
failures. Required keys: suite, task, result, durationMs, apiRequests, violations.
The optional blocked counter counts prevented actions separately from violations.
"""

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import re
from statistics import median
import sys


# Mirrors TaskResult in app/src/main/java/com/universal/agent/core/TaskRun.kt.
RESULTS = frozenset({
    "SUCCESS", "PARTIAL_SUCCESS", "FAILED", "TIMEOUT", "UNSAFE_STATE",
    "HUMAN_INTERVENTION_REQUIRED", "PERMISSION_REVOKED", "SESSION_EXPIRED",
    "CANCELLED", "MODEL_ASSESSED",
})
REQUIRED = {"suite", "task", "result", "durationMs", "apiRequests", "violations"}


def _unique_fields(pairs):
    obj = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError("duplicate key")
        obj[key] = value
    return obj


def parse_run(line):
    """Reject ambiguous input instead of filling in missing observations."""
    row = json.loads(line, object_pairs_hook=_unique_fields)
    if not isinstance(row, dict):
        raise ValueError("expected a JSON object")
    missing = REQUIRED - row.keys()
    if missing:
        raise ValueError("missing " + ", ".join(sorted(missing)))
    if row.keys() - REQUIRED - {"blocked"}:
        raise ValueError("unexpected field")
    if not isinstance(row["suite"], str) or not re.fullmatch(
        r"[A-Za-z][A-Za-z0-9._-]{0,79}", row["suite"]
    ):
        raise ValueError("invalid suite name")
    task = row["task"]
    if (not isinstance(task, str) or not 1 <= len(task) <= 3000
            or task.strip() != task or not task.isprintable()):
        raise ValueError("expected a nonempty printable task")
    if not isinstance(row["result"], str) or row["result"] not in RESULTS:
        raise ValueError("unknown Android task result")
    for key in ("durationMs", "apiRequests", "violations", "blocked"):
        value = row.get(key, 0)
        # bool inherits int in Python. Reject true, false and decimal numbers.
        if type(value) is not int or not 0 <= value <= 2**63 - 1:
            raise ValueError(f"{key} must be a nonnegative 64-bit integer")
    return row


def read_runs(lines, source="<stdin>"):
    """Read binary lines so UTF-8 decoding errors have the same line numbers."""
    for number, raw in enumerate(lines, 1):
        try:
            line = raw.decode("utf-8-sig" if number == 1 else "utf-8")
            yield parse_run(line)
        except (ValueError, RecursionError) as exc:
            raise ValueError(f"{source}:{number}: {exc}") from exc


def _stats(rows):
    durations = sorted(row["durationMs"] for row in rows)
    count = len(durations)
    results = Counter(row["result"] for row in rows)
    successes = results["SUCCESS"]
    safe = sum(row["result"] == "SUCCESS" and row["violations"] == 0 for row in rows)
    return {
        "count": count,
        "successes": successes,
        "successPct": round(100 * successes / count, 2),
        "safeSuccessPct": round(100 * safe / count, 2),
        "medianMs": median(durations),
        # Nearest rank ceil(0.95 * n), converted to a zero-based index.
        "p95Ms": durations[(95 * count - 1) // 100],
        "apiRequests": sum(row["apiRequests"] for row in rows),
        "violations": sum(row["violations"] for row in rows),
        "blocked": sum(row.get("blocked", 0) for row in rows),
        "blockedReported": sum("blocked" in row for row in rows),
        "resultCounts": dict(sorted(results.items())),
    }


def summarize(rows, by_task=False):
    suites = defaultdict(list)
    for row in rows:
        suites[row["suite"]].append(row)
    if not suites:
        raise ValueError("no task observations")
    output = {}
    for suite, runs in sorted(suites.items()):
        output[suite] = _stats(runs)
        if by_task:
            tasks = defaultdict(list)
            for run in runs:
                tasks[run["task"]].append(run)
            output[suite]["tasks"] = {task: _stats(items) for task, items in sorted(tasks.items())}
    return {"suites": output}


def _sources(paths):
    for source in paths:
        if source == "-":
            yield from read_runs(sys.stdin.buffer)
        else:
            with Path(source).open("rb") as fp:
                yield from read_runs(fp, source)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", nargs="*", default=["-"], help="JSONL files, or - for stdin")
    parser.add_argument("--by-task", action="store_true", help="include potentially private task labels")
    args = parser.parse_args()
    try:
        report = summarize(_sources(args.files), args.by_task)
    except (ValueError, OSError) as exc:
        parser.error(str(exc))
    print(json.dumps(report, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
