# UT-04 implementation plan

> **For agentic workers:** Use superpowers:subagent-driven-development for independent service/UI tasks, then integrate and review the complete change.

**Goal:** Ship the approved per-JD recruitment Kanban, matching batches, inline recruiting actions and evidence in a PR into test.

**Architecture:** Recruitment owns a one-query board projection, enrichment/filtering/pagination and refresh orchestration. Company owns cached/batch matching and profile owns bulk verified skills. Frontend reuses the existing interview and offer workflows in an accessible board drawer.

**Tech stack:** Spring Boot 3, Java 21, PostgreSQL, Next.js 16, React 19, Base UI, TanStack Query, dnd-kit, Playwright.

**Spec:** ../specs/2026-12-01-ut04-job-kanban-design.md

## Global constraints

- PR base test; feature/UT-04-job-kanban; title [UT-04]. Keep unrelated source-checkout changes untouched.
- Six columns plus separate withdrawn; 30 cards/column; filter and count before slicing, stable createdAt/id cursor.
- Recruitment board SQL 1–2 statements regardless of applicant count; no cross-schema joins or detail-per-card reads. Identity/matching in <=100-ID batches, separately accounted.
- Cached score 0/null/stale distinguished, data failures explicit, refresh preserves older cached result on failure.
- OFFER/HIRED lifecycle stays UT07: candidate acceptance moves to HIRED; HR confirm-onboard only stamps existing HIRED record.
- HR ownership and STAFF read-only enforced at APIs, including empty JD; applicantId opened in drawer must belong to selected JD.
- Preserve compact round components copied as a prerequisite from the user's previously approved changes.

## Shared interfaces

- Company POST /internal/jobs/{jobId}/match-scores and /match-scores/refresh; Authorization + X-Internal-Key required, roles HR/STAFF. JSON request {userIds: UUID[]} <=100. Response {items:[{userId,score,computedAt,stale}]}; cache misses omitted. Only submitted applicants are eligible (bulk membership below); refresh writes complete existing cache detail and no per-user HTTP/SQL.
- Recruitment POST /internal/applications/members; Authorization + X-Internal-Key required HR/STAFF; request {jobId,userIds}; response {userIds:[UUID]} contains actual applicants, <=100. Company uses one bulk request per matching request rather than hasApplied loop.
- Public GET /api/v1/jobs/{jobId}/board routes to recruitment /recruitment/jobs/{jobId}/board. Query q,minScore,maxScore,matchState=ALL|AVAILABLE|MISSING|STALE,limit(default30,max100),status(optional includes WITHDRAWN),cursor.
- Board response {jobId,jobTitle,companyId,companyName,readOnly,withdrawnCount,matchDataAvailable,columns:[{status,count,hasMore,nextCursor,items:[{applicationId,candidateName,matchScore,matchComputedAt,matchStale,appliedAt,nextInterviewAt}]}]}.
- Public POST /api/v1/jobs/{jobId}/board/matches/refresh routes to recruitment equivalent; query cursor,limit(default100,max100); server chooses distinct actual applicants sorted userId, independent of visible filters. Response {processed,total,failedCount,nextCursor,done}; frontend loops with progress. STAFF may request matching refresh but cannot modify recruitment workflow.
- Existing transition/detail/rounds/scheduling/offer APIs retained. No new bypass endpoint for OFFER/HIRED.

## Review focus

- Wrong company/no applicants, tampered applicant IDs, invalid/cross-filter cursor and stale async results.
- Matching timeout, cache misses, 0 score, stale flag and JD edits concurrent with refresh.
- Concurrent/ambiguous writes must reconcile before another POST; no whole-board stale rollback over newer results.
- STAFF can see detail/interviews/offer without any recruiting mutations, and drawer stays scoped to selected JD.
- Keyboard/touch dragging, focus/modal stacking, mobile horizontal scrolling and load-more correctness.

## Task 1 — company/profile matching batches

Owned files: company-service and profile-service only. Add batch controllers/DTOs, JDBC or repository bulk reads/upserts, profile bulk verified score endpoint/client, tests. Read existing internal-key guards and MatchServiceImpl cache detail format.

- [x] Write contract/security/cache-miss/batch-computation tests and observe failure.
- [x] Implement cached matching bulk read and bulk refresh with one job/skills/catalog fetch per batch, one verified-score batch call, one application-membership call, actual batch upsert, and concurrency guards against stale overwrites.
- [x] Add profile bulk verified skills query preserving role/internal-key checks and 100-ID limits.
- [x] Verify tests, compile, review for hidden N+1 and compatibility with individual matching.

## Task 2 — recruitment board and gateway

Owned files: recruitment-service and api-gateway only. Migration index applications(job_id,status), board DTO/projection/service/controller, internal applicant membership, match bulk client, read-only detail visibility and tests.

- [x] Write board permissions, filters/counts/cursors/statuses/SQL-count and refresh tests; observe failure.
- [x] Implement one JDBC projection constrained to requested JD with next confirmed future interview aggregate; do not call detail per row. Enrich identity in deduplicated <=100 batches, matching by shared endpoints.
- [x] Filter Vietnamese-normalized name/point state before counts and cursor slicing; support WITHDRAWN separately, all six empty columns, validate cursor scope and limits.
- [x] Implement server-owned refresh cursors and explicit partial failure. Distinguish unknown-match service outage from true cache miss during score filtering.
- [x] Add precise gateway route before company /jobs/**, include paths for refresh, extend STAFF detail to read schedule/offer without mutation privileges.
- [x] Run service tests and capture actual SQL/request-count evidence for PR, including 10/100/1000 rows.

## Task 3 — frontend board and recruiting drawer

Owned files: web only. New board types/service/hooks/components/css/routes/tests, dependency, menu and entry links. Reuse InterviewRounds, OfferPanel, ApplicationHistory and authenticated CV download.

- [x] Add failing e2e fixtures for six columns/count/filter/load-more/withdrawn, optimistic transition+rollback+F5, offer form and STAFF readonly.
- [x] Add dnd-kit sensors/handles/keyboard and explicit accessible transition action; stable per-card pending state, failed network reconciliation, no cross-query/session stale rollback.
- [x] HR entry /hr/jobs/{id}/board, STAFF entry /staff/recruitment-board with company then JD selection. Link from existing HR JD/application pages and STAFF menu.
- [x] Drawer URL applicationId, tabs profile/interviews/offer/history, validate job ownership relation, modal focus/scroll/busy behavior. STAFF gets read-only OfferPanel; HR existing actions update board and drawer without leaving board.
- [x] Match filters apply on server before pagination; render real 0/missing/stale distinctions and update matching progress. Keep 30/column and separate withdrawn.
- [x] Run e2e/typecheck/targeted lint and capture desktop/tablet/mobile evidence.

## Integration and delivery

- [x] Install dependencies and test common backend libs; keep original checkout running unchanged.
- [x] Review each independent task and integration contracts; fix critical/important findings.
- [x] Run relevant backend tests against isolated Testcontainers DB (never shared dev database), frontend tests, typecheck/lint and production build.
- [x] Start isolated local stack or selectively override ports, verify actual gateway board, collect reproducible SQL evidence and screenshots.
- [x] Update docs/api/UT-04-job-kanban.md with O(N) metadata limitation, cache freshness semantics, routes/config and acceptance evidence.
- [x] Commit scoped changes, push feature branch and create PR into test with [UT-04] title, SQL logs, tests, screenshots and known limitations. No merge.

## Execution ledger

- Base origin/test: 272c65ab6f700e04f35c6e44990788d8c8fce8f5. Worktree C:/Users/ADMIN/.codex/worktrees/ut04-job-kanban/rikkei-jobs.
- Source checkout has unrelated local changes, retained untouched. Only compact interview components and their tests/spec copied as UT04 prerequisites; no login/db-manager changes copied.

- Verification: company 348, recruitment 285, gateway 44; profile 210 (one existing skip). Edge E2E 46; typecheck/lint/build passed; live workflow 19 assertions, Postman 6 assertions. SQL evidence and screenshots linked in API documentation.
- Review fixes: page generation guards; authoritative recovery before replay; shared drawer busy lock; guarded matching writes shared by single and bulk paths; STAFF read visibility without mutations.

- Integrated origin/test cf151a5 (AI-01/NT-12). Preserved recommendation matching with the shared guarded writer and updated gateway route inventory assertion. Re-ran 46 browser tests, build, lint and affected backend reactor.

- Delivery: https://github.com/Rikkei-JOB/Rikkei-Jobs/pull/50 into test; branch feature/UT-04-job-kanban pushed. No merge performed.
