# TT-03 Internship Progress Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Hiển thị kết quả thực tập IOC trên hồ sơ cá nhân, hồ sơ công khai và cổng HR với quyền công ty, thống kê DB và nhận xét đúng kỳ.

**Architecture:** Mở rộng projection TT-01 trong profile-service và quyền placement TT-02 trong recruitment-service. assessment-service ánh xạ UUID đợt DG-01 với mã PM và cung cấp nhận xét SUBMITTED qua API nội bộ. Frontend dùng chung thẻ và chi tiết, backend tính thống kê và phân trang.

**Tech Stack:** Java 21, Spring Boot 3.3.4, PostgreSQL/Flyway, Next.js 16, React 19, TypeScript, Tailwind, TanStack Query, JUnit/Testcontainers, Playwright. Giữ dependency hiện có.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-12-tt03-internship-progress-design.md).

## Global Constraints

- PR vào `test`, tiêu đề bắt đầu `[TT-03]`; nhánh `feature/TT-03-internship-progress` theo quy ước repository.
- Thiếu điểm cuối kỳ luôn hiện đúng “Đang thực tập”; điểm 0 không phải thiếu.
- Tuần bắt đầu thứ Hai, múi giờ `Asia/Ho_Chi_Minh`, gồm tuần 0 task trong khoảng thiết kế.
- Chỉ `accepted_at IS NOT NULL` là nghiệm thu; trung bình bỏ điểm null, thang 10, HALF_UP hai chữ số.
- HR chỉ đọc kỳ của placement `PLACED` thuộc công ty từ JWT; sai công ty trả 404 kể cả hồ sơ PUBLIC.
- Token chỉ đọc hồ sơ PUBLIC và kỳ có Portfolio IOC visible; không trả email/điện thoại, UUID chủ hồ sơ hoặc LMS ID.
- Nhận xét chỉ `INTERNSHIP`, `SUBMITTED`, đúng user và ánh xạ đợt; không suy luận mapping.
- Không sửa migration cũ, không đọc schema của service khác trong runtime, không thêm job đồng bộ.
- Danh sách task page=1/size=20, tối đa 100; summary/biểu đồ bao phủ toàn kỳ và dùng cùng snapshot DB.
- Đọc DESIGN.md và Next.js local docs trước sửa UI; đọc skill API phù hợp trước sửa contract.
- `.playwright-mcp/` đang untracked từ trước, không đưa vào commit.

## Review Focus

- Hồ sơ bị rút công khai hoặc ẩn Portfolio sau khi đã mở thẻ: request chi tiết kế tiếp phải từ chối (Task 4).
- Điểm 0, điểm null và task có điểm chưa nghiệm thu không được trộn nghĩa (Task 1).
- UTC Chủ nhật đã sang thứ Hai Việt Nam, dữ liệu ngoài khoảng kỳ và kỳ tương lai (Task 1).
- Nhiều kỳ/nhiều phiếu: HR và nhận xét không được lẫn kỳ; CANCELLED không cấp quyền (Tasks 2, 5).
- Assessment timeout, thiếu mapping và thiếu snapshot PM cần ba thông báo đúng, không giả thành rỗng (Tasks 2, 3, 5, 6).

## File structure và giao diện dùng chung

Các tiền tố sau mở rộng thành đường dẫn chính xác, không phải thư mục mới:

- `P` = `server/services/profile-service/src/main/java/com/rikkei/jobs/profile`
- `A` = `server/services/assessment-service/src/main/java/com/rikkei/jobs/assessment`
- `R` = `server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment`
- `PT` = `server/services/profile-service/src/test/java/com/rikkei/jobs/profile`
- `AT` = `server/services/assessment-service/src/test/java/com/rikkei/jobs/assessment`
- `RT` = `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment`

DTO wire được cố định trước để các task không tạo giao diện lệch:

- `InternshipDetailResponse`: metadata kỳ theo spec, `summary`, `weeklyAcceptedTasks`, `tasks`, `mentorFeedback`.
- `Summary(long acceptedTaskCount, BigDecimal provisionalScore)`; `WeeklyAcceptedTasks(LocalDate weekStart, long acceptedTaskCount)`.
- `AcceptedTask(UUID id, String title, BigDecimal acceptedScore, Instant acceptedAt)`; `tasks` dùng `PageResponse<AcceptedTask>` của repo.
- `MentorFeedback(String status, List<MentorComment> items)`; `MentorComment(String mentorName, String overallComment, Instant submittedAt)`.
- Feedback statuses `AVAILABLE`, `UNLINKED`, `UNAVAILABLE`; period status `IN_PROGRESS`, `COMPLETED`.
- Bản public là DTO whitelist riêng, không serialize DTO private rồi xóa field ở FE. Field mentor public là `mentorName`, private giữ `mentorEmail`.

### Task 1: Tổng hợp PostgreSQL và danh sách task

**Files:** Create `P/repository/InternshipStatisticsRepository.java`, `P/service/InternshipStatisticsService.java`, `P/dto/InternshipDetailResponse.java`, `PT/InternshipStatisticsApiTest.java`. Modify `P/repository/InternshipTaskRepository.java`, `P/service/InternshipService.java`, `P/service/InternshipProgressService.java`, `PT/InternshipProgressTest.java`. Migration mới trong `server/services/profile-service/src/main/resources/db/migration/` chỉ thêm index nếu EXPLAIN xác nhận lợi ích; chọn số V kế tiếp chưa tồn tại tại lúc triển khai.

**Interfaces:** `statistics.summary(Collection<UUID> internshipIds) -> Map<UUID, Summary>`; `statistics.weeks(Internship period, LocalDate today) -> List<WeeklyAcceptedTasks>`; `statistics.acceptedTasks(UUID internshipId, int page, int size) -> PageResponse<AcceptedTask>`. DTO và repo thống kê là đầu vào Tasks 3–5; không chứa quyền hay gọi service ngoài.

- [ ] Viết test PostgreSQL thực cho accepted scores [9,8,8.5]: count=3, mean=8.50; thêm accepted null, accepted 0 và unaccepted 10: count=5, mean=6.38. Toàn task chưa có điểm: mean=null. Kiểm tra tuần rỗng và tổng cột=count.
- [ ] Viết test timestamp `2026-09-27T18:00:00Z` thuộc tuần `2026-09-28`; baseline tuần 21/09,05/10,19/10 mỗi tuần 1; kỳ tương lai không task trả weeks=[]; dữ liệu ngoài start/end vẫn được chứa; phân trang không đổi summary.
- [ ] Chạy `mvn -f server/pom.xml -pl services/profile-service -am test '-Dtest=InternshipStatisticsApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'`; xác nhận test đỏ vì thiếu triển khai trước khi viết code.
- [ ] Viết query COUNT/AVG/FILTER và nhóm tuần theo timezone cố định; làm tròn ở ranh giới response. Tạo khoảng tuần theo thuật toán đã duyệt và Clock inject để test; dùng repeatable-read cho một lần đọc detail. Accepted tasks query lọc ở DB, order accepted_at DESC,id, không tải hết rồi phân trang.
- [ ] Chuyển summary list TT-01 và batch progress TT-02 sang repository dùng chung, cập nhật test cũ theo giao diện mới; không N+1 task. Chạy test mới cùng `InternshipProgressTest,InternshipProgressApiTest` và sync IOC regression; tất cả phải xanh. Kiểm tra EXPLAIN trước quyết định index.
- [ ] Commit đúng các file task: `feat(TT-03): aggregate internship progress in database`.

### Task 2: Nhận xét DG-01 đúng đợt qua API nội bộ

**Files:** Create `A/repository/InternshipFeedbackRepository.java`, `A/service/InternshipFeedbackService.java`, `A/controller/InternalInternshipFeedbackController.java`, `A/dto/response/InternshipFeedbackResponse.java`, `AT/InternalInternshipFeedbackApiTest.java`; migration mới trong `server/services/assessment-service/src/main/resources/db/migration/`. Modify security configuration thực tế của assessment nếu cần chain riêng, không thay shared security làm mở quyền service khác.

**Interfaces:** `feedback.lookup(UUID userId, String pmBatchId) -> InternshipFeedbackResponse(status,items)`; `POST /internal/internships/feedback`, body `{userId,pmBatchId}`, header `X-Internal-Key`. Dùng DTO fields theo file structure; endpoint không kiểm tra lại hồ sơ PUBLIC qua profile để tránh vòng gọi. Chỉ consumer tin cậy được gọi.

- [ ] Viết test có mapping, hai nhận xét SUBMITTED cùng kỳ đều trả theo submittedAt DESC/id; loại DRAFT, INTERVIEW, user/kỳ khác, comment rỗng. Missing mapping=UNLINKED; mapped/no comments=AVAILABLE với []. Test key thiếu/sai/rỗng cấu hình đều 401.
- [ ] Chạy `mvn -f server/pom.xml -pl services/assessment-service -am test '-Dtest=InternalInternshipFeedbackApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'`, xác nhận đỏ.
- [ ] Tạo bảng `internship_batch_links` với PK UUID và pm_batch_id UNIQUE NOT NULL, giữ batchId API DG-01 cũ. Triển khai lookup join nội bộ schema assessment; tên mentor lấy identity theo pattern client sẵn có, không đưa email vào response. Timeout lookup tên không làm lộ email; dùng fallback tên “Chưa có thông tin mentor”.
- [ ] Bảo vệ endpoint theo pattern X-Internal-Key hiện có, secret config không rỗng, timeout hữu hạn; mở đúng URL/verb ở Spring Security và vẫn kiểm tra key ở handler. Không thay quyền API DG-01 hiện hành.
- [ ] Chạy test mới và `EvaluationCreateApiTest,EvaluationUpdateApiTest,EvaluationSubmitApiTest,ProfileEvaluationsApiTest`; tất cả xanh. Commit `feat(TT-03): expose submitted internship feedback internally`.

### Task 3: Chi tiết kỳ trên hồ sơ đăng nhập và API nội bộ

**Files:** Create `P/service/InternshipDetailService.java`, `P/client/InternshipFeedbackClient.java`, `P/client/HttpInternshipFeedbackClient.java`, `PT/InternshipDetailApiTest.java`; modify `P/controller/InternshipController.java`, `P/controller/InternalInternshipProgressController.java`, `P/config/ProfileSecurityConfig.java`, `P/dto/InternshipResponse.java` và cấu hình service URL/key ở application config/compose theo pattern repo.

**Interfaces:** `details.ofUser(UUID owner, UUID internshipId, UUID viewer, int page, int size) -> InternshipDetailResponse`; `details.forPlacement(UUID userId, String batchId, int page, int size) -> Optional<InternshipDetailResponse>`. `GET /profiles/{userId}/internships/{id}` là public JWT route; `POST /internal/internships/detail` body `{userId,batchId,page,size}` trả `{available,detail}` cho Task 5 với X-Internal-Key. Không tìm thấy snapshot trả `{available:false,detail:null}`.

- [ ] Test owner xem kỳ private=200; viewer khác chỉ PUBLIC=200, private=404; kỳ user khác=404; thiếu JWT=401; page/size sai=400; điểm 0 => COMPLETED, null => IN_PROGRESS. Nội bộ key sai=401 và lookup đúng user/batch không trả kỳ khác.
- [ ] Test assessment timeout => detail vẫn 200 với mentorFeedback.UNAVAILABLE; UNLINKED khác AVAILABLE []; detail tasks/weekly/summary đúng Task 1. Chạy focused `InternshipDetailApiTest`, xác nhận đỏ.
- [ ] Triển khai service kiểm tra quyền trước truy vấn detail/gọi feedback, dùng Tasks 1–2; deadline hữu hạn và không nuốt lỗi DB thành thiếu dữ liệu. Bổ sung additive summary/status/source vào list TT-01, giữ các field cũ.
- [ ] Chạy `mvn -f server/pom.xml -pl services/profile-service -am test '-Dtest=InternshipDetailApiTest,InternshipProgressApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'`; xanh. Commit `feat(TT-03): add authorized internship detail endpoints`.

### Task 4: Thẻ và chi tiết qua public token

**Files:** Create `P/dto/PublicInternshipDetailResponse.java`, `PT/PublicInternshipDetailApiTest.java`; modify `P/service/CvService.java`, `P/controller/CvController.java`, `P/dto/CvDtos.java`, `P/config/ProfileSecurityConfig.java`, `P/service/InternshipDetailService.java`.

**Interfaces:** `GET /profile/public/{token}` thêm `iocInternships`; `GET /profile/public/{token}/internships/{id}` trả `PublicInternshipDetailResponse`. Giữ nguyên response Portfolio `internships`. `details.publicDetail(String token, UUID id, int page, int size)` tái kiểm tra token/PUBLIC/Portfolio visible và tạo DTO whitelist.

- [ ] Test token hợp lệ/public/visible=200; token sai=404; rút PUBLIC => profile.visible=false, detail=404; ẩn Portfolio sau khi list => detail=404; kỳ khác cùng user chưa visible=404. Assert response JSON không có mentorEmail,userId,lmsUserId hoặc contact email/phone. Test no-store và token route không JWT vẫn đi đến handler.
- [ ] Chạy focused `PublicInternshipDetailApiTest`, xác nhận đỏ; triển khai token authorization trên backend, resolve tên mentor qua identity có timeout/fallback. Không lấy UUID user từ FE để thay thế token.
- [ ] Chạy test mới cùng `CvApiTest,UploadedCvApiTest`; xanh và không thay behavior Portfolio/CV cũ. Commit `feat(TT-03): expose verified internship details by public token`.

### Task 5: HR chi tiết thực tập sinh và gateway

**Files:** Create `R/service/CompanyInternDetailService.java`, `R/dto/CompanyInternDetailResponse.java`, `RT/CompanyInternDetailApiTest.java`; modify `R/controller/CompanyInternController.java`, `R/client/InternshipProgressClient.java`, `R/client/HttpInternshipProgressClient.java`, `server/api-gateway/src/main/resources/application.yml`; add gateway route regression test theo harness test hiện có.

**Interfaces:** `companyDetails.get(UUID companyId, UUID userId, int page, int size) -> CompanyInternDetailResponse`; HTTP `GET /companies/me/interns/{userId}`. `InternshipProgressClient.detail(UUID userId,String batchId,int page,int size)` consume Task 3. Response metadata placement và progressStatus/progress theo spec.

- [ ] Test hr1 đúng placement=200, hr2 cùng user=404 kể cả PUBLIC; CANCELLED=404; nhiều kỳ chỉ đúng placement batch; non-HR=403, thiếu JWT=401, companyId null=403. Verify bằng mock client: không gọi profile khi quyền bị từ chối.
- [ ] Test chưa sync => NOT_SYNCED/progress=null; dependency lỗi => UNAVAILABLE/progress=null; lỗi truy vấn quyền vẫn 5xx. Test route `/api/v1/companies/me/interns/{uuid}` đi recruitment, `/api/v1/companies/...` khác giữ route company. Chạy focused tests xác nhận đỏ.
- [ ] Implement query placement cùng company trong recruitment, không nhận companyId client, không dùng quyền PUBLIC. Thêm client chi tiết có timeout/key, gateway predicate interns/** trước companies/**.
- [ ] Chạy `mvn -f server/pom.xml -pl services/recruitment-service,api-gateway -am test '-Dtest=CompanyInternDetailApiTest,InternshipPlacementApiTest,*Intern*Route*Test' '-Dsurefire.failIfNoSpecifiedTests=false'`; xanh. Commit `feat(TT-03): restrict company intern details to assigned placements`.

### Task 6: FE dùng chung và biểu đồ

**Files:** Create `web/src/app/components/internships/internship-detail.tsx`, `web/src/app/components/internships/weekly-accepted-chart.tsx`, `web/src/app/components/hr-dashboard/hr-intern-detail.tsx`, `web/src/app/(pages)/(app)/hr/interns/[userId]/page.tsx`, `web/e2e/tt03-internship-progress.spec.ts`. Modify `web/src/interface/internship.ts`, `web/src/services/internship.service.ts`, `web/src/services/internship-placement.service.ts`, `web/src/app/components/profile/ioc-internships.tsx`, `web/src/app/components/hr-dashboard/hr-interns.tsx`, `web/src/app/(pages)/p/[token]/page.tsx`, CV public interface/service nơi trang token hiện import.

**Interfaces:** `InternshipDetail` nhận discriminated prop source `{kind:'profile',userId,id}` / `{kind:'public',token,id}` / `{kind:'company',userId}`; query key phải chứa đủ source/token-or-owner/id/page. `WeeklyAcceptedChart` nhận duy nhất weeklyAcceptedTasks từ backend, không tính lại. Thẻ hiện đúng nhãn “Đã xác thực từ lms-pm”.

- [ ] Đọc DESIGN.md và local Next.js docs về route/client data fetching. Viết Playwright route fixtures kiểm tra 3 bề mặt: thẻ/badge, mở chi tiết, null finalScore hiện “Đang thực tập”, 0 hiện 0, phân trang gửi đúng page nhưng giữ summary, bảng chỉ accepted tasks, biểu đồ có tuần 0. Chạy focused test và xác nhận đỏ.
- [ ] Viết test hiển thị AVAILABLE [], UNLINKED, UNAVAILABLE, NOT_SYNCED riêng; lỗi request có thử lại; đổi user/kỳ không hiện dữ liệu cũ; public 404 không giữ chi tiết trước đó. Kiểm tra bàn phím mở/đóng dialog và bảng dữ liệu thay thế biểu đồ.
- [ ] Tạo chi tiết dùng chung với discriminated response type, public DTO không chứa email; dùng dialog pattern hiện có cho thẻ, route riêng HR. Biểu đồ dùng SVG và bảng dữ liệu tương đương vì repo chưa có thư viện chart; không thêm dependency. Dùng backend weekStart để format ngày, tránh đổi timezone ở browser.
- [ ] Tích hợp thẻ hiện có ở hồ sơ cá nhân và /profile/[userId], bổ sung list token, liên kết danh sách HR -> chi tiết. Hiển thị tên mentor/email đúng quyền và syncedAt, responsive theo DESIGN.md.
- [ ] Chạy `npm --prefix web run type-check`, `npm --prefix web run lint`, `npm --prefix web run test:e2e -- tt03-internship-progress.spec.ts tt01-ioc-internships.spec.ts tt02-internship-placements.spec.ts`; tất cả xanh. Commit `feat(TT-03): display internship results across profile and HR pages`.

### Task 7: Seed, tài liệu, kiểm chứng toàn luồng và PR

**Files:** Create `scripts/tt03/seed.ps1`, `scripts/tt03/seed.sql`, `scripts/tt03/fixtures.json`, `docs/api/tt03-openapi.yaml`, `docs/api/TT-03-internship-progress.md`, `docs/api/TT-03-internship-progress.http`, `docs/screenshots/TT-03/`. Modify mock fixture tooling/contract chỉ nếu cần nạp fixture riêng, README và cấu hình OpenAPI aggregation nếu cần; không thay baseline mock/data.json làm hồi quy TT-01.

**Interfaces:** seed dev/test tái sử dụng scripts/tt02/seed.ps1, nạp fixture qua mock tool hợp lệ và gọi sync NT-05. Mapping cố định `evaluation_batch_id=85000000-0000-0000-0000-000000000001` -> `IOC-JB-2026-09`; chỉ tạo phiếu mẫu qua API DG-01 create/update/submit, không chèn SUBMITTED bỏ qua evidence workflow. SQL seed chỉ tạo mapping/dữ liệu hỗ trợ lặp lại an toàn, không đọc schema khác trong runtime.

- [ ] Viết check seed chạy hai lần không nhân kỳ/task/placement/phiếu, sync lại không xóa fixture TT-03; candidate1 giữ count=3, TB=8.50, final=8.5. Bổ sung kỳ candidate3 đã ghép B chưa finalScore và fixture biên task riêng, không đổi baseline. Xác nhận trước cách tìm phiếu demo hiện có để không submit duplicate.
- [ ] Chạy seed, đối chiếu SQL thống kê độc lập với API và nhãn tuần UI. Gọi bằng hr2 vào intern A nhận đúng 404; dùng token ẩn danh đọc task rồi rút PUBLIC xác minh không còn đọc được. Chụp ảnh live sau seed, không chỉ ảnh fixture FE.
- [ ] Cập nhật OpenAPI cả endpoint JWT/token/HR/nội bộ, nullable scores, statuses, 400/401/403/404, phân trang và no-store. Tài liệu ghi lệnh chạy, thứ tự migrate/seed/sync, tài khoản demo, mapping, bảng tuần baseline và dữ liệu expected; không ghi kiểm tra chưa chạy.
- [ ] Chạy suite backend liên quan: `mvn -f server/pom.xml -pl services/profile-service,services/assessment-service,services/recruitment-service,api-gateway -am test`; frontend checks Task 6 chỉ chạy lại khi có thay đổi mới. Chạy mock contract tests nếu thay mock. Ghi lại kết quả và blocker thực tế, không bỏ qua test fail chưa giải thích.
- [ ] Kiểm chứng desktop/tablet/mobile theo DESIGN.md; lưu ảnh hồ sơ cá nhân, public token mở task, HR chart, “Đang thực tập”. Rà toàn diff về quyền, DTO public và secret; `git diff --check` phải sạch.
- [ ] Commit `docs(TT-03): document APIs seed and acceptance evidence`; fetch origin/test, cập nhật nhánh feature và xử lý conflict nếu có, chạy lại checks bị ảnh hưởng. Push feature, mở draft PR vào test tiêu đề `[TT-03] Hiển thị kết quả thực tập IOC trên hồ sơ và cổng doanh nghiệp`, body có cách chạy/dữ liệu mẫu/ảnh/checks. Trả link PR, không merge.

## Self-review

Đã đối chiếu các phần thiết kế: thống kê và tuần (1), DG-01/mapping (2), quyền user và nội bộ (3), token/Portfolio (4), HR/gateway (5), UI/a11y/trạng thái (6), seed/OpenAPI/ảnh/PR (7). Năm Review Focus đều có test ở task sở hữu. Chưa chạy test hoặc triển khai sản phẩm trong bước lập kế hoạch.
