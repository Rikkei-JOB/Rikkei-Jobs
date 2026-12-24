# HR Interview Selection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** HR chọn một người phỏng vấn đang hoạt động cùng công ty. Mentor hết quyền truy cập vòng và phiếu đánh giá phỏng vấn.

**Architecture:** Company-service cung cấp danh sách HR và xác minh HR được chọn bằng liên kết công ty và trạng thái identity. Recruitment-service lưu email đã xác minh để tiếp tục dùng luồng lịch hiện có. Recruitment-service và assessment-service chặn quyền truy cập phỏng vấn của Mentor tại các API tương ứng.

**Tech Stack:** Java 21, Spring Boot, PostgreSQL, Node.js 24, Next.js, TypeScript, Playwright.

**Spec:** [`2026-12-19-hr-interview-and-offer-selection-design.md`](../specs/2026-12-19-hr-interview-and-offer-selection-design.md), phần vòng phỏng vấn.

## Global Constraints

- Mỗi vòng mới chọn một HR cùng công ty, đang hoạt động, có email dùng được. Chọn bằng ID, xác minh khi lưu.
- Chặn quyền Mentor tại máy chủ cho vòng mới và vòng cũ, gồm phiếu đánh giá gắn với phỏng vấn. Giữ dữ liệu lịch sử và luồng đánh giá thực tập.
- Giữ `interviewerEmail` trong dữ liệu vòng và lịch. Không cần migration cho thay đổi này.
- Đọc `web/AGENTS.md`, `DESIGN.md` và tài liệu Next.js cục bộ trước khi sửa giao diện. Dùng JDK 21 và Node.js 24.
- Các đường dẫn Java `controller/...`, `service/...`, `client/...` dưới mỗi module tính từ `server/services/<module>/src/main/java/com/rikkei/jobs/<package>/`. Test Java tính từ package tương ứng dưới `src/test/java`.

## Review Focus

- Công ty có hơn 100 HR hoặc identity trả thiếu tài khoản. Chia lô 100 và chỉ trả tài khoản đủ điều kiện (Task 1).
- HR bị khóa giữa mở form và lưu, hoặc identity không phản hồi. Không tạo vòng và tránh dùng kết quả tra cứu cũ (Task 1).
- Mất phản hồi khi tạo vòng. Kiểm tra kết quả lần gửi và chặn gửi lặp khi trạng thái còn chưa rõ (Task 2).
- ID vòng cũ hoặc ID phiếu đánh giá đã biết. Chặn truy cập trực tiếp và chặn cập nhật trước khi ghi dữ liệu (Task 3).
- URL Mentor cũ và phiếu thực tập truy cập qua đường dẫn riêng. Chuyển URL phỏng vấn về luồng thực tập và kiểm tra luồng TT-04 (Task 4).

---

### Task 1 — Xác minh người phỏng vấn tại backend

**Files**

- Company: `controller/MyCompanyController.java`, tạo `controller/InternalCompanyHrController.java`, `service/CompanyInterviewerService.java`, `dto/response/CompanyInterviewerResponse.java`. Tái sử dụng `repository/CompanyHrRepository.java`, `client/IdentityClient.java` và trạng thái công ty hiện có.
- Recruitment: `dto/request/CreateRoundRequest.java`, `service/InterviewRoundService.java`, tạo `client/CompanyInterviewerClient.java`, `client/HttpCompanyInterviewerClient.java` và `dto/integration/CompanyInterviewer.java`.
- Tests: tạo `CompanyInterviewerApiTest.java`. Sửa `HrApplicationApiTest.java`, `ApplicationRoleAlignmentTest.java`, `InterviewRoundServiceTest.java` và các fixture gọi `new CreateRoundRequest(...)` hoặc POST vòng. Cập nhật `docs/api/company-openapi.yaml` và `docs/api/UT-02-application-pipeline.md`.

**Interfaces**

- Company `GET /companies/me/interviewers` qua `/api/v1`, HR-only, lấy công ty từ principal. Trả `CompanyInterviewerResponse(UUID id, String fullName, String email)[]`. `GET /internal/companies/{companyId}/interviewers/{interviewerId}` dùng `X-Internal-Key`, trả cùng record. Tài khoản không đủ điều kiện trả 404.
- `CompanyInterviewerService.list(UUID companyId): List<CompanyInterviewerResponse>` và `resolve(UUID companyId, UUID interviewerId): CompanyInterviewerResponse` dùng chung điều kiện hoạt động. Đối chiếu ID do identity trả về với liên kết đã truy vấn, trạng thái công ty, `lockedAt`, `status == ACTIVE` và email hợp lệ. Giữ thứ tự ổn định theo tên, email và ID.
- `CompanyInterviewerClient.resolve(UUID companyId, UUID interviewerId): CompanyInterviewer`. Map 404 của nguồn thành `409` cho lựa chọn không còn hợp lệ và map lỗi dependency theo `RecruitmentHttpSupport`. Xác nhận ID trong phản hồi khớp request.
- `CreateRoundRequest(String name, @NotNull UUID interviewerId, Instant scheduledAt, UUID roundId)`. Endpoint `/recruitment/applications/{id}/rounds` trả cùng dữ liệu vòng hiện có, bao gồm `interviewerEmail` đã xác minh.

- [ ] **Viết kiểm chứng Company.** `listsOnlyActiveInterviewersFromCurrentCompany` kỳ vọng JSON chứa HR đang đăng nhập và HR hợp lệ cùng công ty, loại HR bị khóa, khác công ty, email trống và ID không có ở identity. `listsRosterAcrossIdentityBatchBoundary` dùng 101 ID, kiểm tra mỗi lô tối đa 100 và phần tử cuối được trả về. `resolvesOnlyEligibleInterviewersWithInternalKey` kiểm tra 404 cho lựa chọn không hợp lệ và lỗi khi thiếu khóa. Kiểm tra role Mentor bị từ chối ở API danh sách.
- [ ] **Viết kiểm chứng Recruitment.** `createsRoundUsingVerifiedInterviewerEmail` POST `{ "name": "Kỹ thuật", "interviewerId": "<same-company-hr-id>" }` và kỳ vọng 201, `$.interviewerEmail` bằng `hr@example.test` từ backend. `rejectsStaleOrForeignInterviewer` kỳ vọng 409 và số vòng giữ nguyên. `rejectsEmailOnlyRequest` gửi `{ "name": "Kỹ thuật", "interviewerEmail": "hr@example.test" }`, kỳ vọng 400. Khi dependency lỗi, kiểm tra không tạo vòng. Giữ test phân quyền theo công ty và cấp số thứ tự khi tạo đồng thời.
- [ ] **Chạy test và xác nhận thất bại trước khi sửa.** Từ `server/` chạy `mvn -pl services/company-service,services/recruitment-service -am test '-Dtest=CompanyInterviewerApiTest,HrApplicationApiTest,ApplicationRoleAlignmentTest,InterviewRoundServiceTest,InterviewRoundConcurrencyTest' '-Dsurefire.failIfNoSpecifiedTests=false'`. Các kiểm chứng mới phải thất bại do contract hiện tại. Chuẩn bị fixture PostgreSQL/Testcontainers theo các test hiện có.
- [ ] **Triển khai backend.** Chỉ gọi nguồn HR sau khi `requireEditable` kiểm tra role, công ty và trạng thái của đơn. Giữ cơ chế khóa đơn/cấp số vòng, lấy email từ lần xác minh đó. Cập nhật fixture kiểm thử có tạo vòng, dùng stub `CompanyInterviewerClient` với kết quả rõ cho ID hợp lệ và không hợp lệ.
- [ ] **Chạy lại lệnh test.** Các test đã chọn phải qua.
- [ ] **Commit riêng các file của task.** Dùng `feat(UT-02): validate HR interview assignments`.

### Task 2 — Chọn HR trên form thêm vòng

**Files**

- Web: `web/src/app/components/recruitment/interview-rounds.tsx`, tạo `web/src/services/company-interviewer.service.ts`, sửa `web/src/services/hr-application.service.ts`.
- Tests: `web/e2e/ut04-interview-recovery.spec.ts`, `web/e2e/ut06-interviews.spec.ts`. Cập nhật fixture còn gửi `interviewerEmail` khi tạo vòng.

**Interfaces**

- `companyInterviewerService.list(signal?: AbortSignal): Promise<CompanyInterviewer[]>` với `CompanyInterviewer = { id: string; fullName: string | null; email: string }` gọi `/companies/me/interviewers`.
- `hrApplicationService.createRound(id, { name, interviewerId, roundId?, scheduledAt? })`. Dùng `useAuthStore(state => state.user?.id)` để hiển thị **Tôi** cho đúng tài khoản.

- [ ] **Viết kiểm chứng giao diện.** `chooses self or a same-company HR by name or email` kiểm tra **Tôi** đứng đầu, tìm theo email vẫn phân biệt tên trùng, chọn người khác gửi `interviewerId` đúng và request không có `interviewerEmail`. `blocks until roster is available` kiểm tra đang tải, rỗng, lỗi và thử lại. Mở rộng kiểm chứng mất phản hồi để xác nhận **Kiểm tra lại kết quả** chỉ đọc trạng thái và chưa gửi POST lần hai.
- [ ] **Chạy test và xác nhận thất bại trước khi sửa.** Từ `web/` chạy `npm run test:e2e -- e2e/ut04-interview-recovery.spec.ts`. Các test mới phải thất bại do ô chọn chưa tồn tại.
- [ ] **Triển khai ô chọn.** Chỉ tải khi `canEdit`, bỏ phản hồi cũ khi đổi tài khoản hoặc đổi đơn. Dùng điều khiển tìm kiếm và danh sách chọn hỗ trợ bàn phím. Ban đầu chưa chọn. Khi server trả 409 cho HR đã mất điều kiện, tải lại danh sách và yêu cầu chọn lại. Để xử lý kết quả chưa rõ, dùng ID vòng do trình duyệt tạo và gửi lại cùng ID khi thử lại bản nháp. Backend chấp nhận lặp trong cùng đơn, tạo ID khi client không gửi, và không ghi đè vòng của đơn khác.
- [ ] **Chạy lại kiểm chứng.** Chạy fixture trên, chạy `e2e/ut06-interviews.spec.ts` với các điều kiện trong tài liệu UT-06, `npm run type-check` và `npm run lint`. Các lệnh phải thành công.
- [ ] **Commit riêng các file của task.** Dùng `feat(UT-02): add the HR interviewer picker`.

### Task 3 — Thu hồi quyền Mentor ở API

**Files**

- Recruitment: `controller/MentorRoundController.java`, `controller/InternalMentorRoundController.java`, `service/InterviewRoundService.java`, `repository/InterviewRoundRepository.java`. Cập nhật wiring của `client/MentorIdentityClient.java` và `client/HttpMentorIdentityClient.java` nếu trở thành không còn caller.
- Assessment: `service/EvaluationTaskService.java`, `service/impl/EvaluationServiceImpl.java`, `client/EvaluationTaskClient.java`, `controller/EvaluationTaskController.java`, `controller/EvaluationController.java`.
- Tests: `ApplicationRoleAlignmentTest.java`, `InterviewRoundServiceTest.java`, `EvaluationTaskApiTest.java`, `EvaluationCreateApiTest.java`, `EvaluationUpdateApiTest.java`, `EvaluationSubmitApiTest.java`, `EvaluationLinkApiTest.java`. Cập nhật `docs/api/DG-04-mentor-evaluations.md`, `docs/api/DG-04.http`, `docs/api/UT-02-application-pipeline.md`.

- [ ] **Viết kiểm chứng recruitment.** `mentorCannotReadOrChangePreviouslyAssignedRound` tạo fixture vòng cũ có đúng email Mentor, gọi GET `/recruitment/mentor/rounds` và PUT `/recruitment/mentor/rounds/{roundId}`, kỳ vọng 403. Gọi `/internal/mentor-rounds` bằng đúng khóa nội bộ và token Mentor cũng trả 403. HR cùng công ty vẫn đọc và cập nhật vòng qua entry point HR. Kết quả vòng không đổi sau lần bị từ chối.
- [ ] **Viết kiểm chứng assessment.** GET và POST `/mentor/evaluation-tasks` với `INTERVIEW` trả 403. POST `/evaluations` với `INTERVIEW` trả 403. GET `/evaluations/{id}`, GET `/evaluations/{id}/candidate`, PUT `/evaluations/{id}` và POST `/evaluations/{id}/submit` bằng token Mentor sở hữu phiếu phỏng vấn cũ trả 404. Phiếu nháp và skill evidence không đổi. Kiểm tra phiếu `INTERNSHIP` dùng được qua Mentor thường và luồng token TT-04, STAFF/ADMIN vẫn đọc được phiếu lịch sử theo quyền hiện có.
- [ ] **Chạy kiểm chứng trước khi sửa.** Từ `server/` chạy `mvn -pl services/recruitment-service,services/assessment-service -am test '-Dtest=ApplicationRoleAlignmentTest,InterviewRoundServiceTest,EvaluationTaskApiTest,EvaluationCreateApiTest,EvaluationUpdateApiTest,EvaluationSubmitApiTest,EvaluationLinkApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'`. Các kiểm chứng thu hồi mới phải thất bại với phiên bản hiện tại.
- [ ] **Chặn tại backend.** Các API vòng Mentor trả 403 với thông báo nghiệp vụ, trước khi truy vấn vòng. Bỏ việc lấy vòng theo email Mentor sau khi thay thế caller assessment. Trong assessment, chặn `INTERVIEW` ở hai entry point danh sách/mở việc và khi tạo phiếu. Dùng chung kiểm tra Mentor truy cập phiếu có context `INTERVIEW` cho `get`, `update`, `submit`. Áp dụng trước khi trả dữ liệu, lưu hay gửi bằng chứng. Luồng candidate summary dùng guard của `get`. Không xóa hàng dữ liệu lịch sử.
- [ ] **Chạy lại lệnh test.** Các test đã chọn phải qua.
- [ ] **Commit riêng các file của task.** Dùng `fix(DG-04): restrict interview access to recruiting HR`.

### Task 4 — Rút các màn phỏng vấn khỏi khu vực Mentor

**Files**

- Web: `web/src/config/menu.ts`, `web/src/app/(pages)/(app)/[role]/page.tsx`, các `page.tsx` tại `web/src/app/(pages)/(app)/mentor/schedule/` và `mentor/reviews/`, `web/src/app/components/mentor/mentor-overview.tsx`, `mentor-profile.tsx`, `mentor-schedule.tsx`, `mentor-reviews.tsx`, `mentor-parts.tsx`, `mentor-utils.ts`, `web/src/hooks/use-mentor-rounds.ts`, `web/src/services/hr-application.service.ts`, `web/src/app/components/evaluations/evaluation-task-list.tsx` và `mentor-evaluation-form.tsx`.
- Tests: `web/e2e/dg04-mentor-evaluations.spec.ts`, `web/e2e/tt04-evaluation-links.spec.ts`. Rà soát các fixture có `/mentor/reviews`, `/mentor/schedule` hoặc `/mentor/rounds`.

- [ ] **Viết kiểm chứng giao diện.** `mentorSeesInternshipTasksOnly` kiểm tra menu, trang tổng quan và trang phiếu không có mục phỏng vấn. Không gửi request danh sách vòng hoặc task `INTERVIEW`. Truy cập trực tiếp `/mentor/schedule` và `/mentor/reviews?round=<id>` chuyển tới `/mentor/evaluations`. Mentor vẫn mở/lưu phiếu thực tập.
- [ ] **Chạy kiểm chứng trước khi sửa.** Từ `web/` chạy `npm run test:e2e -- e2e/dg04-mentor-evaluations.spec.ts`. Kiểm chứng mới phải thất bại do vẫn còn màn/tab phỏng vấn.
- [ ] **Cập nhật điều hướng và màn hình.** Dẫn người dùng từ đường dẫn cũ về trang phiếu đánh giá thực tập, bỏ truy vấn vòng ở overview/profile và bỏ tab `INTERVIEW` trong khu vực Mentor. Gỡ thành phần và kiểu chỉ phục vụ các màn phỏng vấn khi đã hết caller. Giữ nội dung đánh giá lịch sử ở các giao diện khác có quyền.
- [ ] **Chạy lại kiểm chứng.** Chạy `npm run test:e2e -- e2e/dg04-mentor-evaluations.spec.ts e2e/tt04-evaluation-links.spec.ts`, `npm run type-check`, `npm run lint`, `npm run build`. Các lệnh phải thành công. Kiểm tra ảnh desktop/mobile cho thay đổi giao diện.
- [ ] **Commit riêng các file của task.** Dùng `fix(DG-04): remove interview screens from the mentor workspace`.

## Kiểm chứng tích hợp

- Chạy `mvn -f server/pom.xml clean test` với Docker cho Testcontainers, và chạy fixture Playwright trên Chromium. Với luồng live, làm theo prerequisite trong tài liệu UT-06 và DG-04.
- Triển khai contract chọn HR cùng frontend và backend tương ứng. Mentor phải bị chặn phía máy chủ kể cả khi trình duyệt còn bản giao diện cũ.
- Sau thay đổi mã nguồn, cập nhật graphify theo cùng đường dẫn đã xây graph trong từng module bị sửa. Rà soát diff và đính kèm ảnh cho PR khi mở PR.
