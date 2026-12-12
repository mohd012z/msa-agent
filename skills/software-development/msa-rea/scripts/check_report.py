"""Offline evidence-completeness check for an MSA REA repair report."""
import argparse
import json
import re
from pathlib import Path


def _nonempty(value):
    return isinstance(value, str) and bool(value.strip())


def review_errors(report):
    """Return missing/invalid fields; this cannot verify truth or grant approval."""
    if not isinstance(report, dict):
        return ["report must be an object"]
    errors = []
    for key in ("symptom", "scope", "root_cause", "rollback", "limitations"):
        if not _nonempty(report.get(key)):
            errors.append(f"missing {key}")
    if not isinstance(report.get("revision"), str) or not re.fullmatch(r"[0-9a-f]{40}", report["revision"]):
        errors.append("revision must be a 40-character commit SHA")
    if report.get("root_cause_status") != "confirmed":
        errors.append("root cause not confirmed")
    for key in ("flow", "evidence"):
        values = report.get(key)
        if not isinstance(values, list) or not values or not all(_nonempty(v) for v in values):
            errors.append(f"missing or invalid {key}")
    tests = report.get("tests")
    if not isinstance(tests, list) or not tests:
        errors.append("missing tests")
    else:
        original_pass = False
        for index, test in enumerate(tests):
            if not isinstance(test, dict):
                errors.append(f"test {index}: invalid entry")
                continue
            if not all(_nonempty(test.get(key)) for key in ("command", "evidence", "environment")):
                errors.append(f"test {index}: missing command/evidence/environment")
            status, code = test.get("status"), test.get("exit_code")
            if status == "pass" and type(code) is int and code == 0:
                original_pass |= test.get("original_case") is True
            else:
                errors.append(f"test {index}: not a recorded pass")
        if not original_pass:
            errors.append("original regression case has no recorded pass")
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", type=Path)
    args = parser.parse_args()
    try:
        report = json.loads(args.report.read_text(encoding="utf-8"))
    except (OSError, ValueError) as exc:
        print(f"BLOCKED: invalid report ({type(exc).__name__})")
        return 2
    errors = review_errors(report)
    if errors:
        print("BLOCKED: " + "; ".join(errors))
        return 1
    print("REVIEWABLE: evidence fields complete; truth and approval not verified")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
