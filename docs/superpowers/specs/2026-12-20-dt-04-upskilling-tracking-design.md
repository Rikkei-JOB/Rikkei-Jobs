# DT-04 · Cán bộ theo dõi đào tạo bổ sung theo lớp, khoá — thiết kế

Ngày: 2026-12-20. Nền: `test` tại `ed7608fb` (đã có DT-01, DT-02, DT-03). Trạng thái: chờ duyệt, chưa có plan, chưa có nhánh.

## 1. Mục đích

Cán bộ (STAFF) cần biết ứng viên nào đang học bù, thuộc lớp và khoá nào, đang thiếu kỹ năng gì và học đến đâu, để can thiệp theo cả lớp thay vì từng hồ sơ. Giao: DB, BE, FE của task, PR vào `test` có tiêu đề bắt đầu bằng `[DT-04]`.

Mục tiêu:
- Ba API STAFF: danh sách, tổng hợp, xuất Excel.
- Màn "Đào tạo bổ sung" cho STAFF: thẻ số tổng, biểu đồ cột top kỹ năng thiếu, bảng có lọc, xem lộ trình một ứng viên, nút Xuất Excel.
- Lọc theo lớp ra đúng ứng viên của lớp; top kỹ năng thiếu khớp dữ liệu seed; Excel khớp bảng đang lọc; HR/CANDIDATE gọi API nhận 403.

Không làm (non-goals):
- Không tính lại `readiness` hay khoảng thiếu theo yêu cầu cho cả lớp (chỉ đọc ảnh chụp `gap_results`).
- Không cho STAFF sửa mục tiêu, ghi danh hộ hay đổi lộ trình của ứng viên.
- Không truyền bản sao cohort khi ứng viên đổi lớp ở LMS (xem rủi ro §7).
- ADMIN không nằm trong phạm vi (đề chỉ nói STAFF).

Điều làm hỏng task dù test vẫn xanh: bảng hoặc Excel hiện sai ứng viên của lớp, hoặc số liệu top kỹ năng không đếm từ cùng nguồn với bảng.

## 2. Hiện trạng đã kiểm tra

- `enrollments` (status, progress, score) và `gap_results` nằm ở schema `learning`; `class_code`, `course_name`, `full_name` nằm ở `profile.candidate_profiles`. Không FK chéo; mỗi service có thể trỏ DB riêng.
- `gap_results` chỉ được ghi khi ứng viên gọi phân tích khoảng thiếu hoặc tạo lộ trình. Ứng viên chưa làm vậy thì chưa có dòng nào.
- `readiness` của `GapCalculator` = số kỹ năng đạt × 100 / tổng kỹ năng mục tiêu (làm tròn HALF_UP). Suy ra được từ `gap_results` (đạt khi `gap = 0`).
- `class_code`/`course_name` do profile-service ghi lúc tạo hồ sơ từ LMS; cán bộ không sửa được (`profile_edits` chỉ cho headline, summary, selfSkills).
- Mọi endpoint lộ trình của DT-03 là `/me/...` chỉ cho CANDIDATE.
- Apache POI 5.4.1 đã dùng ở company-service (`CandidateExcelExporter`) và recruitment-service. recharts đã có ở web.
- Test backend chạy trên H2 `MODE=PostgreSQL`, nên SQL không dùng tính năng riêng của Postgres.

## 3. Các cách đã cân nhắc

Nguồn lớp/khoá (đã chọn A): learning-service giữ bản sao cohort, đồng bộ khi ghi danh. Loại B (gọi profile lấy danh sách userId rồi lọc): không phải truy vấn gộp, phân trang và Excel phải ghép trong bộ nhớ. Loại C (đặt API ở profile): lại phải gọi ngược sang learning.

Cách dựng truy vấn (đã chọn A): hai bước. Bước 1 là một SQL phân trang theo ứng viên, trả `userId` và tổng. Bước 2 tải hàng loạt ghi danh và kỹ năng thiếu cho các `userId` đó, ghép trong Java. Loại `json_agg` một câu (vỡ test H2) và bảng đọc dựng sẵn (phải đồng bộ nhiều chỗ, quá mức cần thiết).

## 4. Quyết định về dữ liệu và hợp đồng

Bản sao cohort:
- Bảng `candidate_cohorts(user_id PK, full_name, class_code, course_name, synced_at)`, migration `V6__candidate_cohorts.sql` của learning-service, chỉ mục `(class_code, course_name)`. `enrollments(status)` đã có sẵn từ V3.
- profile-service thêm `GET /internal/profiles/{userId}/cohort` (X-Internal-Key, không qua gateway) trả `{fullName, classCode, courseName}`. Học theo mẫu `InternalRecruitmentCourseController`, kèm một dòng `permitAll` cho `GET /internal/profiles/*/cohort` trong `ProfileSecurityConfig` (thiếu thì learning nhận 401 dù khoá đúng).
- `EnrollmentServiceImpl.enroll` upsert cohort sau khi ghi danh thành công, mỗi lần ghi danh đều upsert (ghi bằng "update trước, insert nếu 0 dòng" vì `ON CONFLICT` không chắc chạy trên H2; gọi profile ngoài transaction, `strip()` giá trị trước khi lưu). Gọi profile lỗi thì ghi danh vẫn thành công, cohort bù sau.
- `EnrollmentRefreshJob` bù cohort cho mọi `user_id` có ghi danh mà chưa có dòng cohort (gồm ghi danh có trước DT-04 và dữ liệu seed).

API (gateway `/api/v1/staff/upskilling/**` → learning, `StripPrefix=2`; controller map `/staff/upskilling`; `@PreAuthorize(Roles.STAFF)`):
- `GET /staff/upskilling?courseName=&classCode=&status=&skillId=&page=&size=`: trả `PageResponse` `{items,total,page,size}`. Mỗi item: `candidate {userId, fullName}`, `classCode`, `courseName`, `target {type,id,name}` (null nếu chưa đặt), `missingSkills [{skillId, name, gap}]` (chỉ `gap > 0`, xếp gap giảm dần), `enrollments [{course {lmsCourseId, name}, progress, score, status}]`, `readiness` (null nếu chưa có ảnh chụp `gap_results`). Sắp xếp ổn định theo `fullName`, rồi `userId`. `page` từ 1, `size` mặc định 20, tối đa 100.
- `GET /staff/upskilling/summary`: `{learningCount, completedCount, topMissingSkills [{skillId, name, candidateCount}]}` (tối đa 5).
- `GET /staff/upskilling/export?<cùng bộ lọc>`: `.xlsx`, tên `upskilling-YYYYMMDD.xlsx`.
- `GET /staff/upskilling/{userId}/learning-path`: lộ trình đã lưu của ứng viên, tái dùng DTO DT-03; ứng viên không có lộ trình thì 404 `NOT_FOUND`.

Ngữ nghĩa bộ lọc: `classCode`, `courseName` so khớp không phân biệt hoa thường (giống profile-service). `status` = ứng viên có ít nhất một ghi danh ở trạng thái đó. `skillId` = ứng viên đang thiếu kỹ năng đó (`gap_results` có dòng `gap > 0`). Bảng vẫn hiện đủ mọi ghi danh của ứng viên dù đang lọc theo status.

Ứng viên đã ghi danh nhưng chưa có mục tiêu hoặc chưa có ảnh chụp: vẫn liệt kê, `target` và `readiness` là null, `missingSkills` rỗng. FE hiện "Chưa đặt mục tiêu" hoặc "Chưa có phân tích".

Summary (calls của tôi): `learningCount` = số ứng viên có ít nhất một ghi danh ENROLLED/IN_PROGRESS; `completedCount` = số ứng viên có ghi danh và mọi ghi danh đều COMPLETED; `topMissingSkills` = đếm ứng viên khác nhau có `gap > 0` theo kỹ năng, hoà thì xếp theo tên. Summary không nhận bộ lọc.

Excel: một dòng mỗi ứng viên, cùng bộ lọc và cùng thứ tự với bảng. Cột: Họ tên, Lớp, Khoá, Mục tiêu, Readiness, Kỹ năng thiếu (nối bằng "; "), Khoá học (mỗi mục `Tên (trạng thái, tiến độ%, điểm)`). Ô bắt đầu bằng `=`, `+`, `-`, `@` phải được chống công thức. Giới hạn 5000 ứng viên; vượt thì trả 400 kèm thông báo tiếng Việt, không cắt âm thầm. Dùng `SXSSFWorkbook`.

## 5. Cấu trúc milestone

Mỗi milestone chạy và test được riêng, có 5–10 task. Nhãn công sức [light]/[medium]/[heavy] chỉ để ước lượng.

### M1 · Bản sao cohort (DB và đồng bộ)
1. [medium] profile-service: `GET /internal/profiles/{userId}/cohort` + test (khoá sai/thiếu từ chối, 404 khi không có hồ sơ).
2. [light] learning-service: migration `V6__candidate_cohorts.sql` + chỉ mục `(class_code, course_name)`; mở rộng `CourseSchemaTest` hoặc test schema tương tự.
3. [light] Entity `CandidateCohort` + `CandidateCohortRepository` (upsert, tìm user chưa có cohort).
4. [medium] `ProfileCohortClient` + `HttpProfileCohortClient` (cấu hình giống `HttpProfileEvidenceClient`, mock/Stub cho test).
5. [medium] `CohortSyncService`; gọi từ `EnrollmentServiceImpl.enroll` theo kiểu chịu lỗi; cập nhật `EnrollmentServiceTest`.
6. [medium] Bù cohort trong `EnrollmentRefreshJob` bằng truy vấn riêng "user có ghi danh mà chưa có cohort" (job hiện chỉ duyệt người còn ghi danh chưa xong, bỏ sót người đã COMPLETED) + test gọi `runOnce()` trực tiếp.
7. [light] Kiểm thử đầu cuối M1 trên H2: ghi danh → có cohort; profile lỗi → ghi danh vẫn ổn → job bù.

Chạm hợp đồng: không chạm `docs/mock-contract.md` hay `docs/conventions.md` (dữ liệu lấy từ profile-service, không gọi thêm LMS).

### M2 · API danh sách và tổng hợp
1. [medium] Bộ lọc và truy vấn bước 1 (phân trang theo ứng viên, `status`, `skillId`, `classCode`, `courseName`) + test từng bộ lọc.
2. [medium] Truy vấn bước 2 (ghi danh và kỹ năng thiếu theo lô `userId`). `gap_results` chỉ tính theo mục tiêu hiện hành của ứng viên (nối `candidate_targets`); ảnh chụp của mục tiêu cũ không được đếm. Cột `current` phải đặt trong dấu nháy nếu truy vấn có chọn.
3. [light] DTO request/response `dto/response` + `mapper` viết tay.
4. [medium] Ghép tên kỹ năng (`SkillCatalogClient`), tên khoá (`skill_course_mappings`, tên dự phòng khi không có), tên mục tiêu; tính `readiness` từ `gap_results`.
5. [medium] `UpskillingService` + impl, phục vụ danh sách và summary.
6. [light] Controller `GET /staff/upskilling` và `/summary`, `@PreAuthorize(Roles.STAFF)`.
7. [light] Test API: STAFF 200; HR, CANDIDATE 403; lớp lọc ra đúng ứng viên; top 5 khớp seed test; ứng viên chưa có mục tiêu vẫn hiện.
8. [light] Gateway: thêm `/api/v1/staff/upskilling/**` vào route `learning` ở `application.yml`; cập nhật `LearningRouteIntegrationTest`; cập nhật bảng route trong `docs/architecture/service-conventions.md`.

Chạm hợp đồng: không chạm hai file được bảo vệ. `service-conventions.md` được sửa (không nằm trong danh sách phải hỏi).

### M3 · Excel và xem lộ trình của ứng viên
1. [medium] Thêm `poi-ooxml` 5.4.1 vào pom learning-service.
2. [medium] `UpskillingExcelExporter` (SXSSF, chống công thức, tiêu đề tiếng Việt).
3. [light] Dùng lại truy vấn M2 không phân trang, đọc theo đợt, giới hạn 5000.
4. [light] Controller `GET /staff/upskilling/export` (đúng Content-Type và `Content-Disposition`).
5. [medium] Test khớp: tạo workbook rồi đọc lại, so với danh sách API cùng bộ lọc (số dòng, thứ tự, giá trị); test ô công thức bị vô hiệu; test vượt giới hạn.
6. [medium] `GET /staff/upskilling/{userId}/learning-path`: viết đường đọc riêng, chỉ đọc lộ trình đã lưu, tái dùng DTO và mapper của DT-03. Không gọi lại `LearningPathServiceImpl.get`, vì hàm đó chuyển JWT của người gọi sang profile-service và còn ghi DB, gọi LMS. 404 khi chưa có lộ trình; test 403 cho HR/CANDIDATE.

### M4 · Màn "Đào tạo bổ sung" (FE)
1. [light] Interface TS, `upskilling.service.ts` (axios `api.ts`), hook TanStack Query.
2. [light] Mục menu STAFF "Đào tạo bổ sung" trong `web/src/config/menu.ts`, trang `/staff/upskilling`.
3. [light] Thẻ số tổng (đang học, đã hoàn thành).
4. [medium] Biểu đồ cột top 5 kỹ năng thiếu (recharts), theo `dataviz`.
5. [medium] Bảng có bộ lọc lớp, khoá, trạng thái, kỹ năng; phân trang; trạng thái rỗng, tải, lỗi.
6. [medium] Bấm một dòng mở lộ trình của ứng viên (ngăn kéo hoặc trang con), tái dùng các thành phần `learning-path` ở chế độ chỉ đọc (kiểm từng thành phần trước: `path-steps` có nút Ghi danh gọi API của ứng viên, phải ẩn hoặc tách).
7. [light] Nút Xuất Excel truyền đúng bộ lọc hiện tại, tải file.
8. [medium] Test Playwright (`web/e2e`) với API giả; chạy `type-check`, `lint`, `build`.

### M5 · Tài liệu, dữ liệu mẫu và bàn giao
1. [light] `docs/api/dt04-openapi.yaml` (4 endpoint) và `DT-04-upskilling.md`.
2. [light] `docs/api/DT-04.http` với request mẫu và kết quả chạy thật.
3. [medium] Script dữ liệu mẫu `scripts/dt04/seed.sql` (vài lớp, ghi danh, cohort, `gap_results`), đủ để top kỹ năng thiếu có số kiểm được.
4. [light] Ảnh chụp màn hình vào `docs/api/screenshots/DT-04/` (theo thư mục ảnh của các task trước).
5. [light] Cập nhật `docs/database/erd.md` (bảng `candidate_cohorts`).
6. [light] Mô tả PR: cách chạy, dữ liệu mẫu, ảnh, danh sách tiêu chí nghiệm thu đã đối chiếu.

Khi bắt đầu thực thi: tạo nhánh `feature/DT-04-upskilling-tracking` từ `origin/test`, PR vào `test`, tiêu đề `[DT-04] ...`.

## 6. Việc để người xây quyết

- Tên mục tiêu khi `target.type = JOB`: dùng cách DT-03 đang lấy tên; nếu không có thì chỉ hiện loại.
- Mã lỗi cụ thể cho vượt 5000 dòng (theo `LearningErrorCode`).
- Hình thức xem lộ trình ở FE (ngăn kéo hay trang con) và bố cục chi tiết.

## 7. Rủi ro đã biết

- Cohort chỉ cập nhật khi ghi danh; nếu ứng viên đổi lớp ở LMS sau khi đã ghi danh thì bản sao cũ cho đến lần ghi danh tiếp theo. Chấp nhận trong DT-04.
- `gap_results` là ảnh chụp: có thể cũ hơn điểm hiện tại của ứng viên. FE nên hiện nhãn "cập nhật lúc" nếu có `computedAt`.
- Ứng viên chưa mở phân tích khoảng thiếu thì không có `readiness`. Đây là hành vi đã chọn (liệt kê, để trống).
