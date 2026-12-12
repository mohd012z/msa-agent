"""Behavior tests for the offline REA evidence-completeness checker."""
import importlib.util
from pathlib import Path

import pytest


SCRIPT = Path(__file__).resolve().parents[2] / "skills/software-development/msa-rea/scripts/check_report.py"
SPEC = importlib.util.spec_from_file_location("msa_rea_check_report", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


def report():
    return {
        "revision": "a" * 40,
        "scope": "authorized local fixture",
        "symptom": "expected count differs",
        "flow": ["input -> counter -> output"],
        "root_cause": "counter increments twice",
        "root_cause_status": "confirmed",
        "evidence": ["counter.py:12; red test log"],
        "tests": [{"command": "pytest test_counter.py", "evidence": "green.log",
                   "environment": "local fixture", "status": "pass", "exit_code": 0,
                   "original_case": True}],
        "rollback": "revert isolated patch",
        "limitations": "full integration not run",
    }


def test_complete_report():
    assert MODULE.review_errors(report()) == []


@pytest.mark.parametrize("key", ["revision", "scope", "symptom", "flow", "root_cause", "evidence", "rollback", "limitations", "tests"])
def test_missing_evidence_fields(key):
    value = report()
    value.pop(key)
    assert MODULE.review_errors(value)


@pytest.mark.parametrize("status,code", [("fail", 1), ("not_run", None), ("pass", 1), ("pass", False), ("pass", "0")])
def test_unverified_test_not_pass(status, code):
    value = report()
    value["tests"][0].update(status=status, exit_code=code)
    assert MODULE.review_errors(value)


def test_hypothesis_not_confirmed():
    value = report()
    value["root_cause_status"] = "hypothesis"
    assert MODULE.review_errors(value)


def test_original_regression_required():
    value = report()
    value["tests"][0]["original_case"] = False
    assert MODULE.review_errors(value)


@pytest.mark.parametrize("value", [None, [], "text", 42])
def test_malformed_report(value):
    assert MODULE.review_errors(value)


def test_malformed_test_entry():
    value = report()
    value["tests"] = [None]
    assert MODULE.review_errors(value)
