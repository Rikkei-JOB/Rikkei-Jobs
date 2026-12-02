# DT-01: Phân tích khoảng thiếu hụt năng lực theo vị trí mục tiêu hoặc JD

Ngày: 2026-12-02 (cập nhật sau khi merge UI-01: danh mục 45 mã). Trạng thái: **đang thực thi** trên nhánh `feature/DT-01-gap-analysis` (M1 đến M5 xong; M6 là tài liệu và PR, plan ở `docs/superpowers/plans/`).
Phụ thuộc: HS-01 (`verified_score`), DN-02 (`job_skills`). DT-03 sẽ làm màn hình hoàn chỉnh trên nền này.

## 1. Mục tiêu và lý do

Ứng viên chọn một mục tiêu (vị trí mẫu hoặc một JD), hệ thống so `verified_score` với mức yêu cầu và trả về danh sách kỹ năng còn thiếu, kèm `readiness` (% kỹ năng đạt) và `priority` để biết nên học gì trước.

**Mục tiêu**
- Hai nguồn mức yêu cầu (vị trí, JD) dùng chung một công thức, một bộ test.
- Mọi con số kiểm chứng được bằng tay từ dữ liệu mẫu có sẵn (ứng viên C1/C2/C3 trong `docs/matching.md`).
- Đủ DB, BE, FE trong một PR, có OpenAPI, `.http`, ảnh màn hình.

**Không làm (non-goals)**
- Màn hình phân tích hoàn chỉnh, gợi ý khoá học, lộ trình học (DT-02, DT-03).
- Quản trị danh sách vị trí (chỉ seed 4 vị trí, không có API sửa).
- Thay đổi công thức điểm khớp DN-06 (`docs/matching.md` giữ nguyên).

**Anti-goal:** kết quả sai âm thầm. Dùng nhầm `self_score`, hoặc liệt kê kỹ năng đã đạt vào danh sách thiếu, đều là thất bại dù code chạy.

## 2. Hiện trạng đã đọc

- `learning-service` (cổng 8084, route gateway `/api/v1/learning/**`) mới chỉ có `ping`: chưa có Flyway, entity, client.
- Điểm xác minh: `GET /internal/profiles/{userId}/verified-skills` (profile-service, `X-Internal-Key` + JWT chuyển tiếp). `HttpProfileSkillClient` ở company-service là mẫu.
- Tên kỹ năng: `GET /skills` của profile-service, công khai.
- `job_skills(job_id, skill_id, required, min_score)` ở company-service. Chưa có đường nội bộ nào đọc ra. `/public/jobs/{id}` chỉ trả JD đang hiển thị.
- Gateway chưa có predicate cho `/me/target`, `/me/gap-analysis`. Tiền lệ: `/me/job-recommendations` gắn vào route `ai`.
- Repo dùng nhánh `test` làm nhánh tích hợp. **PR vào `test`**, không vào `develop` như đề bài.

## 3. Các hướng đã cân nhắc (đã chọn Cách 1)

| Cách | Nội dung | Đánh đổi |
| --- | --- | --- |
| **1 (chọn)** | learning-service tự tính; company-service thêm `GET /internal/jobs/{id}/skills` | Một công thức cho cả hai loại mục tiêu; JD đã đóng vẫn phân tích được; phải sửa company-service một endpoint nhỏ |
| 2 | Gọi `GET /public/jobs/{id}` | Không sửa company-service nhưng JD đóng/hết hạn trả 404 |
| 3 | Dùng lại `GET /jobs/{id}/match/me` (DN-06) | Gắn logic DN-06; vị trí vẫn phải tính riêng, thành hai công thức |

Quyết định của bạn: nút "Phân tích so với JD này" chỉ xem thử (`GET ?jobId=`), **không** đổi mục tiêu đã lưu (cách A).

## 4. Thiết kế

### 4.1 DB (learning-service, Flyway)

`V1__gap_analysis.sql` (cú pháp chạy được trên cả PostgreSQL và H2):

| Bảng | Cột | Ghi chú |
| --- | --- | --- |
| `target_positions` | `id UUID PK`, `code` unique, `name`, `description` | Seed 4 vị trí |
| `position_skills` | `position_id`, `skill_id`, `mandatory BOOLEAN`, `min_score` 1..100, PK `(position_id, skill_id)`, FK `position_id` | `skill_id` là id danh mục profile-service, không FK chéo service |
| `candidate_targets` | `user_id PK`, `position_id NULL`, `job_id NULL`, `chosen_at` | CHECK đúng một trong `position_id`/`job_id` khác NULL; mỗi ứng viên một dòng, đổi mục tiêu là ghi đè |
| `gap_results` | `user_id`, `target_type` (`POSITION`\|`JOB`), `target_id`, `skill_id`, `mandatory`, `required`, `current`, `gap`, `computed_at`, PK `(user_id, target_type, target_id, skill_id)` | Ảnh chụp kết quả, DT-02/DT-03 sẽ đọc; DT-01 không đọc lại. Kiểu cột: `required` INTEGER; `current`, `gap` NUMERIC(5,2); `CHECK (gap >= 0)` |

**Hai chỗ khác đề bài (quyết định của tôi):**
1. Đề bài dùng `required` cho cả "kỹ năng bắt buộc" (để tính HIGH) lẫn "mức yêu cầu" (cột trong `gap_results`, trường JSON `required`). Hai nghĩa trùng tên. Tôi đặt cờ bắt buộc là **`mandatory`** (boolean); `required` giữ nghĩa mức điểm yêu cầu như đề bài. `position_skills` thêm cột `mandatory`.
2. `gap_results` lưu **mọi** kỹ năng của mục tiêu (kể cả `gap = 0`) để dựng lại được `readiness`; API chỉ trả dòng `gap > 0`.

`V2__seed_positions.sql`: 4 vị trí với UUID cố định `00000000-0000-0000-0004-00000000000N`. `skill_id` dùng UUID cố định của 19 mã kỹ năng gốc (`…0001-0000000000NN`, NN thuộc 01..16 và 18..20, **không có 17** vì ENGLISH đã xoá ở profile-service V15; id giữ nguyên dù mã đã đổi ở profile-service V4), vì không join được sang DB service khác. Danh mục hiện có 45 mã (UI-01 thêm 26 mã ở profile-service V20, id `…0021` trở đi), nhưng vị trí mẫu chỉ dùng tập 19 mã gốc. Dữ liệu là mẫu, có thể chỉnh số; B = bắt buộc, U = ưu tiên:

| Vị trí | Kỹ năng (mã `min_score`) |
| --- | --- |
| Java Backend Fresher (`JAVA_BACKEND_FRESHER`) | B: JAVA 70, OOP 60, SQL 60, SPRING_BOOT 60, REST_API 60, GIT 50. U: TESTING 50, DOCKER 40 |
| Frontend ReactJS Fresher (`FRONTEND_REACT_FRESHER`) | B: HTML_CSS 70, JAVASCRIPT 70, REACTJS 65, CLEAN_CODE 50, GIT 50. U: REST_API 40, TEAMWORK 40 |
| Tester (`TESTER`) | B: TESTING 70, SQL 50, REST_API 55, COMMUNICATION 60, AGILE 50. U: GIT 40, LINUX 40 |
| Fullstack (`FULLSTACK`) | B: JAVA 60, SPRING_BOOT 55, SQL 55, JAVASCRIPT 60, REACTJS 60, REST_API 60, GIT 50. U: DOCKER 40, CLEAN_CODE 40 |

Chỉ dùng 19 mã gốc trong profile-service (`docs/conventions.md` mục 6, đã khớp DB sau V4: `TESTING`, `DSA`, `CLEAN_CODE`, `AGILE`, `SECURITY`, `CLOUD`). Không dùng mã cũ của V2 (`UNIT_TESTING`, `PROBLEM_SOLVING`) vì đã bị đổi mã. `TYPESCRIPT`, `NEXTJS`, `CI_CD` hiện tồn tại lại trong V20 nhưng là mã mới với id khác id cũ của V2; vị trí mẫu cũng không dùng chúng.

**26 mã mới của V20 (45 mã tổng) chưa có ánh xạ LMS/Khảo thí/PM**, nên không ai có `verified_score` cho chúng (xem `docs/conventions.md` mục 6). Vì vậy 4 vị trí mẫu không dùng chúng: nếu dùng thì `current` luôn bằng 0 và kỹ năng không bao giờ đạt. DT-01 không thêm kỹ năng, không thêm ánh xạ.

### 4.2 Công thức (`GapCalculator`, lớp thuần Java, dùng chung)

Với mỗi kỹ năng của mục tiêu `(skillId, mandatory, required)`:
- `current` = `verified_score` làm tròn 2 chữ số (HALF_UP); không có thì `0`. **`self_score` không có đường vào.**
- **Kỹ năng chưa có ánh xạ điểm xác minh** (26 mã V20): `JobSkillClient` có thể trả JD đòi các mã này; khi đó `current = 0` và kỹ năng luôn nằm trong danh sách thiếu, đúng theo công thức (không đoán điểm). Chấp nhận ở DT-01; khi mock có ánh xạ cho chúng thì kết quả tự đúng, không cần sửa code. Ghi rõ lưu ý này trong `DT-01-gap-analysis.md`.
- `gap = max(0, required − current)`, 2 chữ số thập phân. Kỹ năng đạt khi `current ≥ required` (khi đó `gap = 0`, khớp `CHECK (gap >= 0)` của `gap_results`); kỹ năng đạt **không** vào danh sách. So sánh bằng `BigDecimal.compareTo` trên `current` đã làm tròn (điểm 69,995 làm tròn thành 70,00 thì đạt mức 70).
- `readiness` = số kỹ năng đạt / tổng số kỹ năng của mục tiêu × 100, số nguyên HALF_UP. Mục tiêu không có kỹ năng nào → `0`, `items` rỗng. (Khác điểm khớp DN-06: đây là đếm kỹ năng đạt, theo đề bài, không có trọng số.)
- `priority`: `HIGH` nếu `mandatory` và `gap > 20`; `MEDIUM` nếu `gap > 10` (gồm cả kỹ năng bắt buộc có `10 < gap ≤ 20`); còn lại `LOW`. Đúng biên: `gap = 20` → MEDIUM, `gap = 10` → LOW.
- Thứ tự `items`: `gap` giảm dần; bằng nhau thì kỹ năng bắt buộc trước, rồi theo mã kỹ năng tăng dần.

### 4.3 API (CANDIDATE; qua gateway thêm tiền tố `/api/v1`)

| Method | Đường dẫn | Mô tả |
| --- | --- | --- |
| GET | `/target-positions` | `[{id, code, name, description, skillCount}]`, xếp theo `id` tăng dần (đúng thứ tự seed) |
| PUT | `/me/target` | Body `{positionId}` hoặc `{jobId}`, đúng một trường (thiếu cả hai hoặc có cả hai → 400 `VALIDATION_ERROR`, khoá lỗi `exactlyOneTarget`; id không phải UUID → 400 `BAD_REQUEST`). Vị trí hoặc JD không có → 404. Thành công → **200** với `{type, id, name}` (xem dưới) |
| GET | `/me/target` | Mục tiêu đã lưu dạng `{type, id, name}`; chưa chọn → 404 `TARGET_NOT_SET` (cần cho FE) |
| GET | `/me/gap-analysis?jobId=` | Có `jobId`: phân tích JD đó, **không** đổi mục tiêu đã lưu. Không có: dùng mục tiêu đã lưu; chưa chọn → 404 `TARGET_NOT_SET` |

`GET /me/gap-analysis` trả:

```json
{
  "target": {"type": "POSITION", "id": "…", "name": "Java Backend Fresher"},
  "readiness": 50,
  "items": [
    {"skill": {"id": "…", "code": "OOP", "name": "Lập trình hướng đối tượng"},
     "mandatory": true, "required": 60, "current": 0, "gap": 60, "priority": "HIGH"}
  ]
}
```

- `target` (trong `gap-analysis`, và thân trả về của `PUT`/`GET /me/target`) có dạng `{type, id, name}`: `type` là `POSITION` hoặc `JOB`, `name` là tên vị trí hoặc tiêu đề JD.
- `current` và `gap` trong JSON là số với 2 chữ số thập phân (`60.00`, `20.88`); `required` là số nguyên. Ví dụ ở trên viết gọn `0` và `60`.
- Mỗi lần gọi tính lại từ đầu, rồi thay thế các dòng `gap_results` của `(user, target_type, target_id)` trong một transaction (xoá rồi chèn). Cả lệnh xem thử `?jobId=` cũng ghi `gap_results` nhưng không đụng `candidate_targets`. Chỉ ghi **sau khi** mọi lời gọi sang service khác đã thành công (lỗi thì không ghi và không xoá bản cũ). Nếu ghi bị trùng khoá do hai request song song, bỏ qua lỗi (ghi log cảnh báo) và vẫn trả 200, vì kết quả trả về không phụ thuộc bản đã ghi.
- Tên kỹ năng lấy từ `GET /skills` một lần cho mỗi request; không có trong danh mục thì dùng chính `skillId` làm `name` và cả `code` (như DN-06); `code` này cũng dùng để xếp thứ tự khi hoà `gap`.
- Mục tiêu đã lưu là JD nhưng JD không còn hợp lệ (company trả 404): `GET /me/target` trả `{type: "JOB", id, name: null}` và **giữ nguyên** dòng đã lưu để giao diện báo "JD không còn khả dụng"; `GET /me/gap-analysis` trả 404 `NOT_FOUND` "Không tìm thấy JD". Company không trả lời → 503 ở cả hai.
- `JOB`: `target.name` là tiêu đề JD. JD được phép khi `status` là `APPROVED` hoặc `CLOSED` (kể cả quá hạn); `DRAFT`/`PENDING`/`REJECTED` trả 404 để không lộ yêu cầu của JD chưa duyệt. Đây là quyết định của tôi.
- Lỗi profile/company không trả lời: 503 `EXTERNAL_UNAVAILABLE`, không thử lại, không bao giờ trả điểm 0 giả. Dạng lỗi `{code, message}`, thông báo tiếng Việt.
- Quyền: `@PreAuthorize(Roles.CANDIDATE)`; người gọi lấy từ JWT, không nhận `userId` từ client.

### 4.4 Liên service

- **company-service (sửa nhỏ):** `GET /internal/jobs/{jobId}/skills` → `{jobId, title, status, skills:[{skillId, required, minScore}]}`, bảo vệ bằng `X-Internal-Key` như `InternalJobController`; trạng thái không hợp lệ hoặc không có JD → 404. Đây là chỗ duy nhất sửa service khác ngoài gateway; ghi rõ trong PR. Tên trường của company (`required` = bắt buộc) ánh xạ sang `mandatory` ở learning-service, `minScore` sang `required`.
- **learning-service:** ba client (`ProfileSkillClient`, `JobSkillClient`, `SkillCatalogClient`), cấu hình bằng `PROFILE_SERVICE_URL`, `COMPANY_SERVICE_URL`, `INTERNAL_SERVICE_KEY` (mặc định khớp `dev-internal-key`); timeout 5 s, không thử lại.
- **Gateway:** thêm `/api/v1/me/target`, `/api/v1/me/gap-analysis`, `/api/v1/target-positions` vào predicate route `learning`.

### 4.5 Frontend (`web/`)

- `src/services/gap-analysis.service.ts`: gọi bốn endpoint trên qua `api.ts`.
- Trang `candidate/gap-analysis`: chọn vị trí từ danh sách (gọi `PUT /me/target`), bảng cơ bản gồm kỹ năng, yêu cầu, hiện tại, thiếu, ưu tiên (badge theo `priority`) và thanh `readiness`. Có `?jobId=` thì hiện dải "Đang xem thử theo JD …" cùng nút "Đặt làm mục tiêu" (`PUT /me/target {jobId}`). Danh sách rỗng thì hiện "Bạn đã đạt mọi kỹ năng yêu cầu".
- `candidate/jobs/[jobId]`: thêm nút "Phân tích so với JD này" dẫn tới `/candidate/gap-analysis?jobId=…`.
- Thêm mục menu cho ứng viên. Đọc `web/AGENTS.md` và `node_modules/next/dist/docs/` trước khi viết code Next.
- Màn hoàn chỉnh (biểu đồ, lộ trình) để DT-03.

## 5. Tác động tài liệu và chỗ cần dừng

| Tài liệu | Tác động |
| --- | --- |
| `docs/mock-contract.md` | **Không chạm.** DT-01 không gọi hệ thống ngoài nào (LMS, Khảo thí, lms-pm, Meet) |
| `docs/conventions.md` | **Không chạm.** Không đổi danh mục kỹ năng (45 mã, 19 mã gốc + 26 mã V20), vai trò hay hợp đồng nội bộ. Nếu khi làm thấy phải sửa (ví dụ vị trí cần kỹ năng chưa có trong danh mục, hoặc cần ánh xạ điểm cho mã V20), **dừng và hỏi** |
| `docs/architecture/service-conventions.md` | Cập nhật bảng route của learning-service (tiền tố gateway mới); đây là tài liệu nhóm nhưng không nằm trong danh sách phải dừng |
| `docs/api/` | Thêm `DT-01-gap-analysis.md`, `dt01-openapi.yaml`, `DT-01.http`; cập nhật OpenAPI của company-service cho endpoint nội bộ |

Không dùng worktree; làm trên nhánh `feature/DT-01-<tên>` tạo từ `test` khi vào giai đoạn thực thi.

## 6. Ví dụ tính tay (dùng làm test nghiệm thu)

Điểm xác minh từ `docs/matching.md` (làm tròn 2 chữ số): C1 Java 82,06, Spring Boot 79,55, SQL 81,15, Git 90; C2 Java 65, SQL 65, Git 80; C3 Java 56,11, Spring Boot 72, SQL 58,85 (không có Git). Các số này đã đồng bộ với profile-service live ở commit `77d6cfd`.

**C1 × Java Backend Fresher → `readiness 50`.** Đạt: Java, SQL, Spring Boot, Git (4/8). Thiếu theo thứ tự: OOP (gap 60, HIGH), REST_API (60, HIGH), TESTING (50, MEDIUM), DOCKER (40, MEDIUM).

**C3 × Java Backend Fresher → `readiness 13`.** Đạt 1/8 (Spring Boot 72 ≥ 60), 12,5 làm tròn nửa lên thành 13. Thứ tự: OOP 60 HIGH, REST_API 60 HIGH, GIT 50 HIGH (bắt buộc nên đứng trước TESTING cùng gap 50), TESTING 50 MEDIUM, DOCKER 40 MEDIUM, JAVA 13,89 MEDIUM (bắt buộc nhưng gap ≤ 20), SQL 1,15 LOW. Java đứng sau DOCKER vì `gap` giảm dần.

**C3 × JD7 (Java/SQL/Git bắt buộc, `min_score` 60) → `readiness 0`.** Git 60 HIGH, Java 3,89 LOW (bắt buộc nhưng gap ≤ 10), SQL 1,15 LOW. Chứng minh phân tích dùng đúng `min_score` của JD.

**C2 × JD7 → `readiness 100`, `items` rỗng** (Java 65, SQL 65, Git 80 đều ≥ 60). Chứng minh kỹ năng đạt không nằm trong danh sách.

**Đổi mục tiêu:** C1 đặt `Java Backend Fresher` rồi đặt `Frontend ReactJS Fresher` thì `target` và `items` đổi theo ngay ở lần `GET` kế tiếp.

## 7. Các milestone

Mỗi milestone chạy và test được riêng, theo thứ tự M1 → M6. Mỗi dòng là một task.

### M1: Khung DB của learning-service (không có API)
Chạy: `mvn -f server/pom.xml -pl services/learning-service -am clean test`; chạy service với Postgres thì Flyway migrate không lỗi.
1. Thêm `flyway-core`, `flyway-database-postgresql` (chép từ identity-service) và H2 test vào pom của learning-service.
2. `V1__gap_analysis.sql`: bốn bảng, CHECK, FK, PK như mục 4.1.
3. `V2__seed_positions.sql`: 4 vị trí và `position_skills` theo mục 4.1.
4. Entity và repository: `TargetPosition`, `PositionSkill`, `CandidateTarget`, `GapResult`.
5. Cấu hình test H2 (`MODE=PostgreSQL`) cho learning-service; `LearningPingControllerTest` vẫn chạy.
6. Test seed: có đúng 4 vị trí; mọi `skill_id` thuộc 19 mã kỹ năng gốc (id `…0001-0000000000NN`, NN 01..20; không dùng mã V20); không `position_skills` nào có `min_score` ngoài 1..100.
7. Test ràng buộc: `candidate_targets` từ chối dòng có cả hai hoặc không có `position_id`/`job_id`.

### M2: Client liên service và endpoint nội bộ của company-service
Chạy: test của company-service và learning-service; gọi `.http` vào company-service.
1. company-service: `GET /internal/jobs/{jobId}/skills` và DTO; trạng thái `DRAFT`/`PENDING`/`REJECTED` hoặc không có JD trả 404.
2. Test company-service: ba trạng thái 404, hai trạng thái 200, sai/thiếu `X-Internal-Key` trả 401.
3. learning-service: `app.profile.base-url`, `app.company.base-url`, `app.internal.service-key` trong `application.yml` và lớp cấu hình.
4. `ProfileSkillClient` (chép mẫu company-service): map `skillId → verifiedScore`, chuyển tiếp JWT.
5. `JobSkillClient`: trả `{title, skills}`; JD 404 thành `ResourceNotFoundException`.
6. `SkillCatalogClient`: `GET /skills`, trả map `id → {code, name}`.
7. Exception handler của learning-service: 503 `EXTERNAL_UNAVAILABLE`, mọi lỗi của client đều qua đây; khoá cấu hình rỗng cũng vậy.
8. Test client bằng server HTTP giả (MockRestServiceServer hoặc tương đương): thành công, lỗi, timeout.

### M3: Vị trí và mục tiêu (BE) cùng gateway
Chạy: test learning-service; `PUT/GET` qua gateway với JWT ứng viên mẫu.
1. `GET /target-positions` kèm `skillCount`.
2. `PUT /me/target` cho `positionId`: ghi đè một dòng `candidate_targets`.
3. `PUT /me/target` cho `jobId`: kiểm tra JD qua `JobSkillClient`, rồi ghi.
4. Validation: thiếu cả hai hoặc có cả hai trường → 400 `VALIDATION_ERROR` tiếng Việt; id lạ → 404.
5. `GET /me/target` (404 `TARGET_NOT_SET` khi chưa chọn).
6. `@PreAuthorize(Roles.CANDIDATE)`: HR/MENTOR/STAFF/ADMIN nhận 403.
7. Gateway: thêm ba predicate vào route `learning` (giữ nguyên id và thứ tự route vì `GatewayRoutesTest` kiểm danh sách id) và thêm test định tuyến cho ba đường mới; cập nhật bảng route trong `service-conventions.md`. Làm trên `test` đã cập nhật (có route `recruitment-board` mới của UT-04).
8. Test API (H2 + client giả): đặt vị trí, đổi sang JD, đổi lại; người khác không đọc được mục tiêu của mình.

### M4: Tính khoảng thiếu và `GET /me/gap-analysis`
Chạy: `GapCalculatorTest`, `GapAnalysisApiTest`; dữ liệu mẫu ở mục 6.
1. `GapCalculator` thuần Java theo mục 4.2, không phụ thuộc Spring.
2. `GapCalculatorTest`: bốn ví dụ mục 6, biên `gap = 20` và `gap = 10`, `current > required`, không có điểm, `self_score` không có đường vào, mục tiêu rỗng.
3. Nguồn mức yêu cầu: `position_skills` cho vị trí, `JobSkillClient` cho JD (ánh xạ `required`/`minScore` như mục 4.4).
4. `GapAnalysisService`: ghép điểm xác minh, danh mục tên, tính, dựng `target`.
5. Lưu `gap_results` bằng xoá rồi chèn trong một transaction; test lưu đủ mọi kỹ năng kể cả `gap = 0`.
6. `GET /me/gap-analysis`: có `?jobId=` thì xem thử và không đổi `candidate_targets`; không có thì dùng mục tiêu đã lưu; chưa chọn → 404.
7. Lỗi client → 503, không ghi `gap_results`.
8. `GapAnalysisApiTest`: bốn ví dụ mục 6, đổi mục tiêu đổi kết quả, xem thử JD không đổi mục tiêu đã lưu.

### M5: Frontend
Chạy: `npm run type-check && npm run lint && npm run build` trong `web/`, rồi `npm run dev` cùng gateway và các service.
1. `gap-analysis.service.ts` và kiểu TypeScript cho bốn endpoint.
2. Bộ chọn vị trí mục tiêu (danh sách từ `/target-positions`, đánh dấu mục tiêu hiện tại).
3. Bảng khoảng thiếu: kỹ năng, yêu cầu, hiện tại, thiếu, ưu tiên (badge).
4. Thanh `readiness`, trạng thái rỗng, trạng thái chưa chọn mục tiêu, trạng thái lỗi 503.
5. Trang `candidate/gap-analysis` với dải xem thử `?jobId=` và nút "Đặt làm mục tiêu".
6. Nút "Phân tích so với JD này" ở `candidate/jobs/[jobId]`.
7. Mục menu cho ứng viên.
8. Ảnh màn hình (Playwright): vị trí đang chọn, xem thử theo JD, danh sách rỗng.

### M6: OpenAPI, tài liệu và đóng gói PR
Chạy: kiểm tra từng tài liệu bằng cách chạy thật các request trong `.http`.
1. `docs/api/dt01-openapi.yaml` (bốn endpoint) và cập nhật OpenAPI của company-service (endpoint nội bộ).
2. `docs/api/DT-01.http`: các request mục 6, dùng token ứng viên mẫu.
3. `docs/api/DT-01-gap-analysis.md`: bảng, công thức, ví dụ tính tay, lưu ý (`mandatory` khác `required`, quy tắc JD hiển thị, 26 mã V20 chưa có điểm xác minh nên luôn `current = 0`).
4. Phần "cách chạy" cho PR: lệnh khởi động profile/company/learning/gateway/web, tài khoản và dữ liệu mẫu.
5. Chạy toàn bộ `mvn -f server/pom.xml clean test`; ghi kết quả.
6. Chạy `lint` và `build` ở máy (CI không chặn lỗi frontend).
7. Mở PR **vào `test`**, tiêu đề `[DT-01] …`, mô tả có cách chạy, dữ liệu mẫu, ảnh màn hình, ghi chú sửa company-service và gateway. Một bạn trong nhóm review trước, mentor duyệt.

## 8. Để người thực thi quyết định
- Đặt tên package và lớp theo cấu trúc `controller/service/repository/entity/dto/client/config` của các service khác.
- Cách giả client trong test (MockRestServiceServer hay WireMock) theo cái đang dùng trong company-service.
- Hình thức trực quan của badge ưu tiên và thanh `readiness`, miễn đủ các cột đề bài.

## 9. Điểm tôi tự quyết, cần bạn kiểm
1. Cột `mandatory` thay cho `required` boolean trong `position_skills` (mục 4.1).
2. `gap_results` lưu cả kỹ năng đã đạt (mục 4.1).
3. `readiness` = đếm kỹ năng đạt, không trọng số (mục 4.2).
4. Hoà `gap` thì bắt buộc trước, rồi theo mã kỹ năng (mục 4.2).
5. JD chỉ phân tích được khi `APPROVED` hoặc `CLOSED` (mục 4.3).
6. Số liệu `min_score` của 4 vị trí mẫu (mục 4.1) là con số do tôi đặt, có thể chỉnh.
7. PR vào `test` thay vì `develop`.
8. Vị trí mẫu chỉ dùng 19 mã gốc; JD dùng mã V20 vẫn phân tích, nhưng các mã đó luôn `current = 0` cho tới khi có ánh xạ điểm (mục 4.2).
9. Dạng trả về `{type, id, name}` của `PUT`/`GET /me/target` (200), `name: null` khi JD đã lưu không còn hợp lệ (mục 4.3).
10. `gap` không âm, `current`/`gap` hai chữ số thập phân, `code` mặc định bằng `skillId`, bỏ qua lỗi trùng khoá khi ghi snapshot song song (mục 4.2, 4.3).
