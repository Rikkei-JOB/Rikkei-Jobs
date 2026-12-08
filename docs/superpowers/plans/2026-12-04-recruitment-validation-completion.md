# Recruitment validation completion plan

**Spec:** ../specs/2026-12-04-recruitment-validation-completion-design.md
**Execution:** Inline, reuse existing services and locks, no new dependencies.

- [x] Add failing API tests for revision reasons, NO_SHOW, offer schedule/calendar gates, early onboarding and revoke/reissue/old-link behavior.
- [x] Add compatible migration, audit fields and enum mappings. Implement guards and versioned revoke/reissue under the application lock; preserve notifications and expiry semantics.
- [x] Implement HR/mentor reason and NO_SHOW controls, offer date checks in Vietnam time, revoke confirmation, reissue and history; show revoked offers to candidates without response actions.
- [x] Update affected fixtures and assertions, verify backend suite and focused browser regressions, typecheck/lint/build, inspect responsive screens and review final diff.

## Verification and review

- Seven new API cases initially failed on the intended missing conditions, then passed. Final recruitment backend suite: 311 passed, no errors/failures/skips; common-core: 14 passed. Includes actual PostgreSQL constraints through Testcontainers, MockMvc ownership checks, concurrent revoke/accept (one winner), version-specific expiry, maximum-length revoke reason, mentor correction reason, and notification/email version routing.
- Main browser regression: 54 passed, 3 opt-in screenshot cases skipped. Additional board/match/validation run: 28 passed. Final validation/visual run: 7 passed, including HR/mentor NO_SHOW and reason controls, legacy result reset without a schedule, UTC+7 input in an America/New_York browser, exact onboarding date, revoke/reissue history, and candidate revoked-offer UI. Runs overlap; totals are not additive.
- Production build, TypeScript, focused ESLint and git diff --check passed. Both checked-in OpenAPI specs passed local Postman syntax lint with event reporting disabled. Local schemas keep UT-02 syntax validation self-contained.
- Read-only independent reviewer found no actionable issues in migration, locks, dates, version/history and notification routing. Responsive screenshots in docs/design/recruitment-validation/ were inspected. Test upstreams are mocked; no production data was modified.
- Old fixtures now provide confirmed elapsed schedules, explicit correction reasons and clocks after startDate where required; no production rule was weakened for tests. V13 preserves prior migration checks, including a non-null decline reason, and retains historical offers.
- Changes remain uncommitted on feature/UT-02-jd-applications-pass-fail. Running application containers were not redeployed; Flyway applies V13 when the updated backend starts.
