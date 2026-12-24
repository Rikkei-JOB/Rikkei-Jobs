# Interview slot manager implementation plan

**Spec:** ../specs/2026-12-05-interview-slot-manager-design.md
**Execution:** Inline; reuse current services, locks, controls and notification outbox.

- [x] Add failing API tests for batch edits, immutable history, stale writes, retry, selected schedule safeguards and ownership.
- [x] Add V14 metadata/token migration, DTOs, batch endpoint and atomic update/notification behavior; preserve old creation endpoint and block legacy reschedule bypass.
- [x] Replace slot-proposal-form with the approved date/time/duration manager; keep draft/reconciliation local and use shared controls. Render history and future confirmed-schedule rescheduling safely.
- [x] Update affected fixtures and OpenAPI, run backend/browser regressions and typecheck/lint/build, inspect desktop/tablet/mobile, obtain code review.

## Verification

- Backend: 320 recruitment-service tests passed; common-core's 14 tests also passed. Evidence: `.runtime/slot-manager-backend-verified.log`.
- Browser: the broad targeted regression run passed 35 cases and exposed two validation-message failures. After correcting RangeError handling, all 16 cases in the slot-manager/UT06 rerun passed, including both failing cases. These runs overlap; their totals are not additive. Evidence: `.runtime/slot-manager-ui-regression.log` and `.runtime/slot-manager-ui-verified.log`.
- TypeScript, focused ESLint, production build, OpenAPI syntax lint and `git diff --check` passed. Build and contract evidence: `.runtime/slot-manager-build.log` and `.runtime/slot-manager-openapi-final.log`.
- Inspected screenshots at desktop, tablet and mobile sizes in `docs/design/interview-slot-manager/`; save controls remain visible and mobile fields fit the viewport.

## Review resolution

- Restored read-only schedule/history access after a round receives a result or the viewer cannot edit.
- Preserved raw timestamps, including seconds and fractional precision, for unchanged slots; covered with a microsecond timestamp fixture.
- Invalid or partially cleared edits stay in the draft and show validation errors rather than silently removing stored slots.

## Delivery state

Implemented on `feature/UT-02-jd-applications-pass-fail`. Changes remain uncommitted and unpushed. Running containers were not redeployed and their databases were not migrated; V14 is applied when the updated backend starts.
