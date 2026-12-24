# TT-01 IOC internships implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans for inline execution, or superpowers:subagent-driven-development if the user chooses delegated execution. Steps use checkbox syntax for tracking.

**Goal:** Hiển thị kỳ thực tập IOC và đồng bộ idempotent sang Portfolio/bằng chứng kỹ năng, kể cả kỳ chưa chốt điểm.

**Architecture:** Extend the existing NT-05 fetch/apply transaction in profile-service. Persist all valid PM internships/tasks; retain external_records as the finalized evidence source, and let HS-01 normalize/recompute once. Reuse HS-03 ownership/public visibility and profile UI components.

**Tech Stack:** Java 21, Spring Boot, Flyway, PostgreSQL/H2 tests; Next.js 16/React/TypeScript; Express mock; existing Playwright.

**Spec:** ../specs/2026-12-05-tt01-ioc-internships-design.md (approved 2026-12-05).

## Global Constraints

- Branch feature/TT-01-ioc-internships from latest test; PR targets test; Conventional Commits.
- No duplicate sync jobs, no direct mock calls from GET, no new package dependencies.
- No fake score 0 for pending internships; valid finalScore is in [0,10].
- Preserve candidate Portfolio role overrides, description, visibility, order and media.
- API errors must not render as empty data; private profiles remain inaccessible to other users.
- Read applicable Postman skills before changing HTTP contracts and web/AGENTS.md, DESIGN.md and local Next.js guides before UI changes.
- Do not alter unrelated .playwright-mcp files or existing UT-02 changes.

## Review Focus

- Pending-to-final and final-to-pending transitions remove stale evidence; exercise in Task 2.
- Missing source dates must not refresh evidence age on every sync; exercise in Task 2.
- Role explicitly cleared by candidate must stay cleared after group changes; exercise in Task 3.
- Task rename/removal and malformed task snapshots must not inflate acceptedTaskCount or erase good data; exercise in Task 2.
- Existing seed Portfolio and simultaneous syncs must retain IDs/media and remain unique; exercise in Tasks 2/3.

## Task 1: Contract fixtures and migration

**Files:**
- Create server/services/profile-service/src/main/resources/db/migration/V21__ioc_internships.sql (verify next version after switching to test).
- Modify mock/data.json, docs/mock-contract.md, mock/README.md.
- Create mock/test/ioc-internships.test.js.
- Create docs/api/tt01-openapi.yaml and docs/api/TT-01-internships.http using established repo formats.

**Interfaces:** PM internship adds topicCode; each task adds taskId, preserving all existing fields and endpoint. Internal tables gain stable UUID IDs, UNIQUE(user_id,batch_id), UNIQUE(internship_id,external_task_id), nullable final_score, and portfolio_projects.ioc_role_customized=false.

- [x] Verify repository status, fetch origin/test and prepare the authorized feature branch without carrying unrelated tracked edits. Save the approved design and this plan on TT-01; use current checkout unless user chooses an isolated worktree.
- [x] Locate Maven in existing tooling (mvn is not currently on PATH), then establish baseline with ExternalSyncApiTest, SourceRecordMapperTest, PortfolioApiTest and ProfileDemoDataSeederTest; discover actual mapper test name first. Run npm test --prefix mock.
- [x] Write fixture contract test: candidate1 has one internship, finalScore=8.5, unique nonempty taskIds for three accepted tasks, topicCode=JAVA_BACKEND; candidate2 list is empty.
- [x] Run node --test mock/test/ioc-internships.test.js and observe missing-code failure.
- [x] Add stable codes to mock fixture and document codes, full task snapshots, nullable scores and date fallbacks. Add the migration constraints/indexes defined by the approved spec without editing applied migrations.
- [x] Define OpenAPI responses and 401/403/404 rules before controller code; preserve NT-05 counts semantics. Validate YAML and rerun fixture tests: PASS.
- [x] Commit feat(TT-01): define IOC internship data and mock contract.

## Task 2: Atomic internship/task projection and skill evidence lifecycle

**Files:**
- Create entity/Internship.java, entity/InternshipTask.java and their repositories under server/services/profile-service/src/main/java/com/rikkei/jobs/profile/.
- Create service/sync/InternshipSyncService.java in the same package root.
- Modify service/sync/SyncService.java, SyncApplier.java and SourceRecordMapper.java; modify external-record query helpers if required.
- Create src/test/java/com/rikkei/jobs/profile/sync/IocInternshipSyncTest.java; extend ExternalSyncApiTest.java for regression compatibility.

**Interfaces:** InternshipSyncService.apply(UUID userId, List<JsonNode> pm, Instant now) runs inside the existing locked transaction and returns void. SyncApplier.apply gains the raw PM list argument; all existing callers/tests are updated together. Final PM SourceRecord keeps <lmsUserId>:<batchId> as source_key and uses topicCode as source_code.

- [x] Add failing integration cases for: 1 internship/3 tasks, repeat sync stable IDs, concurrent sync uniqueness, task rename/removal, pending internship persistence, score 8.5->9 yielding evidence 85->90, score removal retiring evidence, topic changes retiring old skill links, unmapped topic preserving internship, malformed snapshot/invalid score rollback, source failure preserving prior rows.
- [x] Add timestamp test: finalized internship without acceptedAt/endDate uses first successful finalization time and retains it on unchanged re-sync. Include manual_override regression: effective evidence score stays overridden while internship score reflects source; pending internship remains unverified.
- [x] Run focused tests with Maven -pl services/profile-service -am test and -Dsurefire.failIfNoSpecifiedTests=false; observe the new tests fail for missing TT-01 behavior.
- [x] Implement stable upserts and per-internship full task reconciliation. Validate PM before writes; skip/log tasks missing taskId as designed, reject malformed snapshots, and preserve internships absent from a response. A record missing topicCode is persisted without verified evidence.
- [x] Adapt NT-05 fetch/apply to feed pending PM directly into the same transaction without forcing pending data into external_records. Update finalized record mapping, verification revocation and timestamp fallback, respecting overrides and lock ordering. Recompute once after flush.
- [x] Seed PM/JAVA_BACKEND mappings to JAVA, SPRING_BOOT, SQL in the new migration; use existing mapping conventions. Rerun focused sync/skill tests: PASS; verify no duplicate evidence path.
- [x] Commit feat(TT-01): sync IOC internships tasks and skill evidence atomically.

## Task 3: Portfolio creation and seed transition

**Files:**
- Modify entity/PortfolioProject.java, service/PortfolioService.java and config/ProfileDemoDataSeeder.java.
- Extend service/sync/InternshipSyncService.java for Portfolio projection using existing repository operations.
- Extend PortfolioApiTest.java, ProfileDemoDataSeederTest.java and IocInternshipSyncTest.java.

**Interfaces:** Existing Portfolio APIs stay compatible. ioc_role_customized records a real candidate role change; sync updates default role only while false. Source IOC projects retain unique(user_id,internship_id).

- [x] Add failing tests for pending/finalized project creation; source-owned name/date refresh; preserving edited role including empty/null, description, visible, order and media; automatic role group refresh before customization.
- [x] Add seed transition test: candidate1 IOC-JB-2026-09 adopts the known seed internship UUID; project ID/media remain unchanged, custom role survives, restart does not recreate the old seed project. Unrelated IOC projects remain untouched.
- [x] Observe RED, then implement project upsert, customization flag and exact seed recognition. Stop seeding the temporary IOC project. No fuzzy matching or deleting candidate content.
- [x] Rerun Portfolio/seed/sync tests: PASS. Commit feat(TT-01): maintain IOC portfolio without overwriting candidate edits.

## Task 4: Read API and profile block

**Files:**
- Create controller/InternshipController.java, dto/InternshipResponse.java and service/InternshipService.java under profile-service.
- Create src/test/java/com/rikkei/jobs/profile/InternshipApiTest.java.
- Create web/src/interface/internship.ts, web/src/services/internship.service.ts and web/src/app/components/profile/ioc-internships.tsx.
- Modify web/src/app/(pages)/(app)/candidate/profile/page.tsx and web/src/app/(pages)/(app)/profile/[userId]/page.tsx.
- Create web/e2e/tt01-ioc-internships.spec.ts.

**Interfaces:** mine(UUID userId) and ofUser(UUID ownerId, UUID viewerId) return List<InternshipResponse>. GET /profiles/me/internships requires CANDIDATE. GET /profiles/{userId}/internships requires authenticated owner or PUBLIC profile. Response: id,batchId,batchName,groupName,topicName,mentorEmail,startDate,endDate,finalScore,acceptedTaskCount,syncedAt. Frontend IocInternships({userId?:string}) reuses existing profile read-only pattern.

- [x] Add failing API tests for own/private/public/unauthenticated/role handling, empty [], nullable score, accurate acceptedTaskCount, latest startDate first and stable ID tie-break. Run tests and observe RED.
- [x] Implement query/controller/service and ON_OPEN reuse; no synchronous network fetch in GET. Return 404 for inaccessible profiles. Rerun API tests: PASS.
- [x] Read local Next.js docs and DESIGN.md; add browser tests for 1 period/3 accepted tasks, pending score “Chưa có”, empty “Bạn chưa có thông tin thực tập IOC”, loading, retryable API error, public read-only view and mobile overflow. Use existing route-mock/login patterns.
- [x] Observe browser RED; add typed API client/component and mount in both profile pages, with loading/error/empty states and last sync time. Reuse current profile refresh pattern, no unbounded polling.
- [x] Run npm run type-check --prefix web, focused ESLint and the TT-01 Playwright file: PASS. Inspect desktop/tablet/mobile rendered UI and preserve screenshots under runtime artifacts.
- [x] Commit feat(TT-01): show IOC internships in candidate profiles.

## Task 5: Final regression, documentation and review

**Files:** docs/api/TT-01-internships.md, README.md, relevant existing NT-05/HS-03 docs and the plan progress checkboxes.

- [x] Run the complete profile-service suite with required common modules, npm test --prefix mock, frontend typecheck, focused lint, production build, TT-01 browser tests and relevant HS-03/profile regressions. Inspect every exit code and test report; fix any regression before reporting success.
- [x] Use the applicable Postman API-testing workflow for saved repeatable GET checks (live/mock origin recorded), not an unsupported claim from code inspection. Report tool/service limitations concretely if unavailable.
- [x] Update API docs, dev/mock instructions and all acceptance results; explain score normalization and manual override behavior. Include exact commands and actual output counts.
- [x] Request one fresh whole-branch review through the applicable skill. Resolve material findings with focused regression tests and rerun affected checks. Run git diff --check and verify branch/status.
- [x] Commit docs(TT-01): document IOC sync and acceptance evidence. Leave the branch reviewable; do not merge or publish without authorization.

## Execution and verification

User approved native execution in this chat. Implemented on feature/TT-01-ioc-internships from origin/test. Final review found an exact-key revocation bug; reproduced RED (expected 3 evidences, got 0), fixed, and covered by the 15-case TT-01 integration suite. Missing task IDs preserve previously known tasks; exact candidate1 legacy PM seed evidence is retired. Postman workspace init could not discover the spec; local collection/HTTP verification ran with no cloud upload. The branch is retained for review without merge or publication. Commits are consolidated by backend, frontend and verification artifacts because they share one contract.
