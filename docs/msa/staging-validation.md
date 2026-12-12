# MSA consolidated staging validation

Baseline main: `5d3c05977bb3c8b7cfd6b3e39d96f6e35a9e0662`. The branch starts from REA draft PR #7 head `bb698835b590851b5d76d770697ea89dbae19603`. It consolidates session export count and lazy prompt iteration, bounded continuation overlap, existing delegation-cap overshoot repair, prompt-cache tail selection, skill-directory snapshots and bounded usage-anchor hashing. It does not change the configured resource caps, discard history, alter the approval system, enable billing or rename MSA.

## Existing runtime integration seam

`agent/skill_commands.py::resolve_auto_load_skills` and `agent/system_prompt.py::_auto_load_parts` already support session-scoped skill preloading. In an explicitly authorized staging profile, after installing and discovering the bundled `msa-rea` skill, append its name to the existing list (do not replace other entries):

```yaml
skills:
  auto_load:
    - msa-rea
```

Start a fresh staging session and verify the loaded skill. Existing missing/disabled-skill behavior remains intact. Context-skipping child agents and review forks intentionally skip auto-load. This is guidance, not mandatory runtime enforcement. The offline `check_report.py` validates evidence fields only; it cannot certify truth, approve a change, or authorize deployment. Do not inject a blanket output gate into normal chat without a verified technical-task contract, explicit scope, and integration tests.

## Required validation before merge

1. Use the repository's canonical test runner in a full staging checkout:
   `scripts/run_tests.sh tests/agent/test_msa_staging_performance.py tests/agent/test_tool_guardrails.py tests/hermes_cli/test_session_export.py tests/tools/test_skills_tool.py tests/skills/test_msa_rea_skill.py tests/skills/test_authoring_standards.py -q`.
2. Run adjacent tests and the full suite. Test two separate profile homes, disabled/missing skill, cancellation and multiple sessions. Verify no cross-profile cache leakage.
3. Verify concurrent cap admission and recovery on the actual dispatcher. The sequential cap repair does not establish an aggregate tree-wide budget or concurrency guarantee.
4. Compare original and staging baseline on identical tasks, same model, history, configuration and hardware. Measure p50/p95 time-to-first-token, completion latency, RSS, token usage, task correctness and regression outcomes. Count failed tasks, not just successful runs.
5. Check the stable-session input assumption for lazy export and the transcript-mutation assumption for chunked hashing. Do not remove full history checks to improve a benchmark.

## Evidence and limitations

37 local source-excerpt fixture tests and 22 local REA report-checker tests passed; these are not integrated runtime evidence. Five new real-module behavioral regression tests were added and syntax-compiled, but were not run against a full repository because the local checkout could not resolve github.com. No CI dispatch, merge or deployment. The HF helper, provider repair PR #4, MSEEPE integration proposal and CLI alias PR #6 are separate changes requiring their own verification.

Rollback: revert the individual staging commits (or abandon this isolated staging branch). Keep main unchanged until validation and approval.
