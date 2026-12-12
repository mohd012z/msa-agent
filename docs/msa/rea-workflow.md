# MSA — Mandatory REA problem-solving workflow

MSA is the product name. Hermes remains the underlying compatible architecture. REA is mandatory for technical diagnosis and scoped engineering changes, proportionate to the task. This standard is guidance plus an offline report check, not a new agent runtime or an authorization layer.

| Stage | Deliverable | Exit condition |
| --- | --- | --- |
| Trace | Authorized scope, pinned revision, input-to-output map | Identify the contract and first divergence |
| Diagnose | Reproducer and evidence | Confirm the cause, or report a blocker |
| Plan | Minimal patch, impact, ownership, acceptance, rollback | Approved scope and resource constraints |
| Repair | Reviewable staging change | No unrelated mutations |
| Verify | Original regression, adjacent checks, independent review | Record actual results and remaining risks |
| Learn | Revision-bound verified findings | Separate facts from assumptions and unknowns |

For feature work, establish an acceptance test and baseline contract rather than inventing a bug. Use existing systematic-debugging, test-driven-development and delegated task machinery where relevant. Scale independent work in bounded waves; never raise configured caps merely to complete more tasks. No automatic billing, deployment, merge, external message, or permission escalation. Preserve history, cache contracts and existing HardGuard/SoftRail controls.

## Repair evidence report

Store a local JSON report; use real values, never the example placeholders as evidence. The checker intentionally requires a confirmed cause and recorded passing original regression to mark a repair report reviewable. A diagnostic-only, incomplete, or failed investigation remains blocked. Unexecuted optional checks belong in limitations, not fabricated passes. Record any failed checks; they block reviewability until resolved and rerun with retained evidence.

```json
{
  "revision": "<40-character source commit SHA>",
  "scope": "authorized files and environment",
  "symptom": "expected vs actual",
  "flow": ["entrypoint -> function -> output"],
  "root_cause_status": "confirmed",
  "root_cause": "first violated contract",
  "evidence": ["revision:path:line and reproduction log"],
  "tests": [
    {"command": "actual command", "environment": "fixture/integration/CI/device", "evidence": "actual log path", "status": "pass", "exit_code": 0, "original_case": true}
  ],
  "rollback": "revert isolated change",
  "limitations": "unexecuted checks and risks"
}
```

From the repository root, run `python skills/software-development/msa-rea/scripts/check_report.py report.json`. Exit 0 means fields are complete, 1 means review blocked, 2 means malformed/unreadable input or command usage. This check does not establish evidence authenticity or authorize anything. A human or independent reviewer must examine the evidence and existing approvals still apply. Run the checker tests via `scripts/run_tests.sh tests/skills/test_msa_rea_skill.py -q` in a full checkout.
