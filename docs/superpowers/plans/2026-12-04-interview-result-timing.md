# Interview result timing implementation plan

**Goal:** Enforce the approved end-of-interview boundary for HR and mentor decisions.
**Spec:** ../specs/2026-12-04-interview-result-timing-design.md
**Approach:** Execute inline; retain application locks, existing authorization and schedule data contracts.

- [x] Add API regression tests for before/end/after boundary, missing/cancelled/replaced schedules, DONE before end, mentor parity, and PENDING notes. Observe failures first.
- [x] Guard PASS/FAIL in InterviewRoundService before mutation; enrich mentor rounds with batch scheduleMap.
- [x] Share a small frontend timing helper, use endAt in HR/mentor classification and editors, and refresh eligibility at the boundary.
- [x] Update affected test fixtures with valid ended confirmed schedules; run backend suite, relevant browser tests, frontend typecheck/lint and review diff.

## Results and review

API timing regression initially failed on five cases as expected; UI regression initially failed because result controls remained enabled. Final recruitment suite: 299 passed, no failures/errors/skips (plus 14 common-core tests passed). Browser checks: 42 passed and 3 opt-in screenshots skipped in the combined run; the three remaining layout assertions were updated to expect the newly locked “Chờ kết quả” control and all three passed on rerun. This covers 45 passing browser cases in total, including all 10 new HR/mentor timing cases and existing candidate journey regressions. TypeScript, focused ESLint and git diff --check passed.

Verification uses isolated Testcontainers PostgreSQL with MockMvc and mocked external clients, and browser HTTP fixtures. No production records were changed. Relevant logs are under .runtime/interview-timing-*.log. Reviewed schedule selection after rescheduling, shared application lock, failed-write atomicity, exact UTC boundary, DONE not bypassing endAt, unchanged score/audit behavior, and note-only saves. Maven incremental build encountered stale parameter metadata; a clean build resolved it without a source/config change. Existing test fixtures now include confirmed elapsed schedules rather than bypassing the new rule. Changes remain uncommitted on feature/UT-02-jd-applications-pass-fail.
