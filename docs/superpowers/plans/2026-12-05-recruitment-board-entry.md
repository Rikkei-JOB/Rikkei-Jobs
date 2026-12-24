# Recruitment board entry implementation plan

**Goal:** Implement the navigation proposal approved by the user's “triển khai đi”.
**Design:** Keep the existing per-JD application workspace. Add Danh sách / Bảng tuyển dụng modes there; share candidate name/status filters through URL state. Replace the board link in the job table with Xem hồ sơ ứng tuyển targeting that JD. Keep old board URLs usable for bookmarks, with a link to the application workspace. Reuse existing board behavior and UI primitives; no API changes or new dependencies.
**Approach:** Embedding the existing board avoids duplicating its drag/drop, pagination and recovery logic. A separate board page would split the application workspace; rebuilding the board adds unnecessary risk.
**Constraints:** Preserve prior uncommitted work and current branch. Score filters remain board-specific; their URL values survive switching. Shared filters and JD context must survive browser history and detail return navigation.

- [x] Add browser regressions for job entry, mode switching, filter preservation, detail return and responsive layout; observe expected failure.
- [x] Embed the existing board, add shared mode/filter controls, update job entry/back navigation and allowed return query fields.
- [x] Run targeted browser regressions, TypeScript, lint and build; inspect desktop/tablet/mobile screenshots and review the scoped diff.

## Evidence

- Initial browser run failed on the missing new job entry. First implementation run identified test fixture/locator issues (job summary shape, ambiguous search label and return-link text); these were corrected against existing contracts and controls. History assertion now waits for the controlled mode/URL change before going back.
- Existing board, race and interview/offer recovery suites: all 27 cases passed in `.runtime/board-entry-regression.log`. That run also contained the earlier history assertion failure in the new suite.
- Final new-entry, per-JD recruitment and role-alignment run: all 20 cases passed in `.runtime/board-entry-verified.log`, including all eight new cases. Together with the unchanged board suites this covers 47 distinct passing cases.
- TypeScript and focused ESLint passed. Production build passed: `.runtime/board-entry-build.log`. `git diff --check` passed.
- Inspected desktop (1440), tablet (834) and mobile (390) screenshots in `docs/design/recruitment-board-entry/`; browser checks also cover 360px without horizontal document overflow.
- Fresh reviewer identified loss of validated return filters in the detail-to-board link. Fixed by reusing the sanitized return query only when it matches the application's JD, then setting board mode/application ID; covered by the new detail-return regression.
- Implemented in the existing dirty workspace on `feature/UT-02-jd-applications-pass-fail`, preserving prior work. No new dependencies, API changes, commit, push or container deployment.

## Local commit delivery — 2026-12-05

At the user's subsequent request, renamed the local branch to `feature/UT-02-recruitment-workflow` and grouped the completed work into backend (`acc8aa8`), workflow UI (`6a2adb8`), board navigation (`053f8b7`), and documentation/screenshot commits. The five pre-existing unpublished commits remain unchanged. No commits were pushed and no containers were deployed. Temporary `.playwright-mcp/` artifacts remain outside the commits.
