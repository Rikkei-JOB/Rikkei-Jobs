# Apply Dialog and Uploaded CV Library Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Implement the approved application popup with reusable, account-owned uploaded PDF CVs and immutable application snapshots.

**Architecture:** Reuse profile-service's uploaded_files storage and add nullable cv_name metadata to identify saved CVs without including certificate/portfolio files. Keep system CVs separate and preserve the existing {cvId, coverLetter} apply contract: the owned /profile/cvs/{id}/pdf endpoint resolves either a saved uploaded CV or a generated CV. Recruitment continues copying PDF bytes to its existing immutable snapshot storage.

**Tech Stack:** Java 21, Spring Boot/JPA/Flyway, existing PDFBox, Next.js/React/TypeScript, Base UI, Lucide, existing MockMvc and Playwright.

**Spec:** docs/superpowers/specs/2026-11-26-apply-dialog-uploaded-cvs-design.md

## Global Constraints

- PDF tối đa 5MB (5 * 1024 * 1024 bytes).
- Thư giới thiệu không bắt buộc, tối đa 5.000 ký tự.
- Popup desktop tối đa 680px, radius 16px, padding 24px; mobile padding 16px, no horizontal overflow at 360px.
- Three tabs: CV hệ thống / CV đã tải / Tải CV mới.
- Uploads persist by account independently of application submission.
- No DOC/DOCX conversion, contact form, public file URLs, new dependencies, or change to the system CV limit.
- Preserve application submission conflict, snapshot, focus restoration and uncertain-result reconciliation behavior.
- Read web/AGENTS.md, DESIGN.md and installed Next.js documentation relevant to client components before product edits. Use an isolated workspace following the worktree skill at execution time.

## Review Focus

- Cross-account or delayed network responses must not reveal or select another user's CV.
- A generic certificate PDF must not become an application CV merely because its UUID is known.
- Disguised PDFs, encrypted/unreadable PDFs, empty files and files above 5MB must fail before library persistence.
- Upload timeout can mean a successful save; inspect the library before permitting another save.
- Source deletion, tab switching, long filenames and short viewports must not cause lost snapshots, stale selection or inaccessible actions.

---

### Task 1: Persist and manage the uploaded CV library

**Files:**
- Create: server/services/profile-service/src/main/resources/db/migration/V18__uploaded_cv_library.sql
- Modify: server/services/profile-service/src/main/java/com/rikkei/jobs/profile/entity/UploadedFile.java
- Modify: server/services/profile-service/src/main/java/com/rikkei/jobs/profile/repository/UploadedFileRepository.java
- Modify: server/services/profile-service/src/main/java/com/rikkei/jobs/profile/service/ProfileFileService.java
- Create: server/services/profile-service/src/main/java/com/rikkei/jobs/profile/controller/UploadedCvController.java
- Create: server/services/profile-service/src/test/java/com/rikkei/jobs/profile/UploadedCvApiTest.java

**Interfaces:**
- GET /profile/uploaded-cvs returns UploadedCvSummary[] with {id, name, sizeBytes, createdAt}, newest first.
- POST /profile/uploaded-cvs accepts multipart part file, returns 201 and UploadedCvSummary.
- DELETE /profile/uploaded-cvs/{id} returns 204; owner-only and only saved CV records.
- ProfileFileService provides listCvs(UUID owner), uploadCv(UUID owner, MultipartFile file), deleteCv(UUID owner, UUID id), and Optional<Download> findCvPdf(UUID owner, UUID id).
- Download remains the existing {bytes, contentType, filename} record. UploadedCvSummary can be a nested record in ProfileFileService, following existing Download style.

- [x] Write MockMvc tests for save/list after independent requests, exact original PDF download, different owner 404, unauthenticated/HR access denial, deletion and generic uploads absent from the library.
- [x] Add validation tests: empty, image renamed .pdf, invalid PDF body with PDF signature, encrypted PDF, >5242880 bytes, Unicode/path-like/long filenames safely normalized for display and response headers.
- [x] Run `mvn -pl services/profile-service -am test -Dtest=UploadedCvApiTest -Dsurefire.failIfNoSpecifiedTests=false` from server and confirm expected failures before implementation.
- [x] Add nullable cv_name VARCHAR(255), constraint that non-null cv_name requires application/pdf, and index for owner/library ordering. Existing uploaded_files rows remain generic uploads.
- [x] Extend existing upload storage for CV-only saves, reusing current storage/type/size checks and existing PDFBox to validate parseability, unencrypted status and at least one page. Normalize filename to a basename and bounded readable value; preserve Vietnamese characters. Do not allow arbitrary file paths or alter generic upload acceptance rules.
- [x] Save bytes and metadata with rollback cleanup; use existing transaction patterns. Delete only owned CV rows, clean disk after commit, and log cleanup failure without making an already committed deletion appear unsuccessful. Saved CVs are private and immutable; replacing means adding a new entry.
- [x] Implement candidate-only controller with private, no-store responses. Do not expose library records through the public profile.
- [x] Run new tests and existing profile file/CV tests; confirm system CV limit and file/certificate behavior unchanged.

### Task 2: Resolve saved PDFs through the existing application path

**Files:**
- Modify: server/services/profile-service/src/main/java/com/rikkei/jobs/profile/controller/CvController.java
- Modify: server/services/profile-service/src/test/java/com/rikkei/jobs/profile/UploadedCvApiTest.java
- Modify: server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/CandidateApplicationApiTest.java or the existing snapshot test owning integration fixtures
- Reference: server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment/client/HttpProfileCvClient.java
- Reference: server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment/service/impl/ApplicationServiceImpl.java

**Interfaces:**
- GET /profile/cvs/{id}/pdf keeps generated CV behavior; saved uploaded CV IDs return their exact original application/pdf bytes after ownership/library checks.
- Application payload stays {cvId: UUID, coverLetter?: string}; no source URL or client-provided bytes accepted by recruitment.

- [x] Write failing tests proving uploaded CV IDs resolve through the owned PDF endpoint, generic file IDs and foreign-owner IDs return 404, and generated PDFs keep their existing behavior and headers.
- [x] Resolve findCvPdf(owner,id) first; otherwise use the current generated PDF renderer. Keep private,no-store, nosniff, valid disposition and inline=true behavior. No fallback to arbitrary /files records.
- [x] Add recruitment regression coverage using uploaded-style source bytes: submit, inspect candidate and authorized HR snapshot bytes, remove source, read unchanged snapshot. Retain existing wrong-owner and submission conflict tests.
- [x] Run `mvn -pl services/profile-service,services/recruitment-service -am test -Dtest=UploadedCvApiTest,CvApiTest,CandidateApplicationApiTest,CvSnapshotStorageTest,ApplyApplicationFailureTest -Dsurefire.failIfNoSpecifiedTests=false` from server.

### Task 3: Build the three-tab application popup

**Files:**
- Modify: web/src/services/application-cv.service.ts
- Modify: web/src/interface/application.ts
- Modify: web/src/app/components/applications/apply-dialog.tsx
- Create: web/src/app/components/applications/application-cv-picker.tsx
- Create: web/src/app/components/applications/apply-dialog.css
- Modify: web/e2e/ut01-apply.spec.ts
- Modify: other E2E callers selecting the old application CV dropdown, located with `rg 'application-cv|selectOption|Chọn CV' web/e2e`

**Interfaces:**
- Keep listApplicationCvs(): Promise<CvChoice[]> for generated CVs and its existing environment path override.
- Add UploadedCvChoice {id:string,name:string,sizeBytes:number,createdAt:string} and service methods listUploadedCvs(), uploadApplicationCv(file:File), deleteUploadedCv(id:string), downloadApplicationCv(id:string):Promise<Blob>.
- Upload uses FormData and overrides Axios's JSON Content-Type so the browser supplies the multipart boundary.
- ApplicationCvPicker receives selected CV ID, onChange(id:string), disabled state and a callback for upload/delete busy state; it clears effective selection when changing source. Prefer feature-local state and existing primitives over a new data framework.

- [x] Update Playwright fixture coverage before implementation: generated CV radio submits original payload; empty tabs display appropriate actions; uploading valid PDF selects its saved record; closing/reloading then reopening lists and reuses it for another job.
- [x] Add tests for oversize/wrong-type/multiple dropped files; server upload failure preserves cover letter; upload timeout forces library reload before retry; deletion clears selected entry; download uses authenticated blob requests.
- [x] Add tests for late responses after account change/close, independent source loading failures, rapid double-click save/submit, source switching, long Unicode filenames, keyboard tabs/radios and focus return.
- [x] Run targeted E2E and confirm expected failures for the new interactions.
- [x] Implement the typed client methods, native file input/dropzone, tab panels and radio cards. Use existing Tabs/Button/Base UI and Lucide; loading, empty, error/retry, progress and uncertain-save states must be visible. Native file input remains keyboard accessible; reject multiple files explicitly.
- [x] Load each source independently with session/request guards. Disable save/submit/delete while a related mutation runs; check the current session before acting on responses. Reset stale state by account/job and preserve the letter across source selection and request errors.
- [x] On upload success select the returned record and open CV đã tải. On uncertain upload, reload the authoritative list and ask the user to choose/check the saved item before allowing another save; never auto-retry the mutation.
- [x] Open previews using an authenticated Blob/object URL; clean object URLs on replacement/unmount with appropriate lifetime. Allow blocked popup fallback with an accessible preview/download link. Never expose bearer tokens in URLs.
- [x] Apply the approved header, 680px width, surface/radio states, responsive three-tab labels and fixed-in-popup footer in a feature-scoped stylesheet. Keep shared career-dialog styles stable for other dialogs.
- [x] Preserve submit/reconcile code paths and snapshot note. Update old E2E selectors to radios without reducing assertion coverage.
- [x] Run `npm run type-check`, `npm run lint`, `npm run build` and relevant Playwright apply/CV/candidate job suites from web.

### Task 4: Visual checks, API documentation and final review

**Files:**
- Modify: docs/api/HS-04-cv.md
- Modify: docs/api/UT-01-applications.md
- Create: docs/design/apply-dialog/README.md and screenshot artifacts

- [x] Document library endpoints, response shape, 5MB PDF validation, owner checks, deletion and the unchanged apply payload with dual CV ID resolution.
- [x] Capture and inspect 1440×1000, 834×1112 and 390×844 views: selected generated CV, saved CV library, new-file selection, empty, error and busy. Label fixtures. Check 360px, short viewport, long job/company/filename, keyboard and reduced motion.
- [x] Verify against running backend where available: upload real PDF, reload library, apply by returned ID, inspect the immutable snapshot after removing the library source. Report mocked and real verification separately if infrastructure is unavailable.
- [x] Review the complete diff against the approved spec, security checks, rollback cleanup and related CV UI. Run final checks only as justified by edits/failures; report actual results and remaining limits.
- [x] Mark plan tasks completed as verified; leave unrelated user changes untouched. Commit only task-owned paths when appropriate to the execution workflow.


## Execution results (26/11/2026)

- Implemented in managed worktree on codex/apply-cv-library, based on local test branch.
- Backend RED: UploadedCvApiTest failed with missing endpoints; GREEN: profile-service 169 tests, 0 errors/failures, 1 configured skip. Recruitment 155 tests, 0 errors/failures using isolated PostgreSQL.
- UI RED: missing upload tab. Initial-load race RED reproduced after review; fixed by invalidating stale library responses after a mutation. Final full Playwright suite: 130 passed, 18 configured skips.
- Type-check/build passed. Lint has 0 errors and the pre-existing commitlint.config.mjs anonymous-default-export warning.
- Captured and inspected desktop/tablet/mobile/narrow screenshots with labelled API fixtures.
- Ruling: No deployment to the user's running service stack. Backend API/byte preservation checked with Spring tests; browser workflow checked with API fixtures. A combined browser-to-live-microservices exercise was not run.
- Ruling: Existing Testcontainers Docker discovery failed against the host engine; use an isolated postgres:16-alpine container via UT01_TEST_DB_URL. Existing mock Express dependencies supplied through a local junction.
- Ruling: Web dependency junction is incompatible with Turbopack; installed the locked dependencies inside the worktree.
- Fresh reviewer reported one P2 race (old initial library GET overwrites upload success), reproduced and fixed; full suites passed after fix.
