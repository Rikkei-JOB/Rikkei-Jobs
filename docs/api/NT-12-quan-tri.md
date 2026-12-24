# NT-12 · Quản trị: danh mục kỹ năng, trọng số, mẫu phiếu, nhật ký

| Mục | Giá trị |
| --- | --- |
| Mã task | T023304 |
| Nhánh | `feature/NT-12-quan-tri-he-thong` |
| Backend | `profile-service` (bảng, API `/admin/*`, `/me/data-reports`, `/score-weights`, `POST /internal/change-logs`), `assessment-service` (API `/admin/evaluation-templates` trên bảng mẫu phiếu của DG-01), `common-core` (chặn `/admin/**` cho ADMIN ở tầng URL), `api-gateway` (route mới) |
| Frontend | Trang trong khung quản trị: `/admin/skills`, `/admin/score-weights`, `/admin/evaluation-templates`, `/admin/data-reports`, `/admin/change-logs` (`web/src/app/components/admin/*`); nút "Báo dữ liệu sai" ở `web/src/app/components/skills/*` |
| Phụ thuộc | HS-01 (`skills`, `skill_evidences`), NT-05 (sửa tay bản ghi nguồn), DG-01, DG-03 (xem mục 3) |

## 1. Mục tiêu

ADMIN cấu hình hệ thống mà không cần sửa code. Mọi lần sửa dữ liệu đều có lý do và lịch sử.

- **Danh mục kỹ năng.** Thêm, sửa tên và nhóm, bật/tắt. Kỹ năng đã có dữ liệu (bằng chứng, điểm hoặc ánh xạ nguồn) không xoá cứng được, chỉ tắt. Kỹ năng tắt không chọn mới được ở form JD và ở phần kỹ năng tự khai, nhưng bằng chứng và điểm cũ vẫn giữ nguyên và vẫn hiện trên hồ sơ.
- **Trọng số nguồn điểm.** Gồm LMS, EXAM, INTERNSHIP, MENTOR. Phải gửi đủ 4 nguồn và tổng đúng bằng 100.
- **Mẫu phiếu đánh giá.** Mẫu của DG-01 (assessment-service): tên, vị trí áp dụng, bối cảnh (thực tập hoặc phỏng vấn), bật/tắt, danh sách tiêu chí theo thứ tự (kỹ năng, mô tả, trọng số tương đối). Mẫu đã có phiếu chấm thì không đổi được tiêu chí và bối cảnh, chỉ nhân bản thành mẫu mới.
- **Sửa hồ sơ, sửa bằng chứng.** Bắt buộc nhập lý do. Mỗi trường thay đổi ghi một dòng `change_logs` gồm giá trị cũ và mới.
- **Báo dữ liệu sai.** Ứng viên báo một bằng chứng sai. ADMIN xem, sửa bằng chứng nếu cần, rồi đóng báo cáo kèm kết quả. Ứng viên thấy kết quả ngay trong hồ sơ.
- **Lịch sử thay đổi.** Lọc theo loại dữ liệu và khoảng ngày.

## 2. Cơ sở dữ liệu

`profile-service`, `V17__nt12_admin.sql` (schema `profile`):

| Bảng | Ghi chú |
| --- | --- |
| `skills.active` | Cột mới, mặc định `TRUE`. |
| `score_weights(source PK, weight, updated_by, updated_at)` | Seed ban đầu ở V17 là LMS 30 / EXAM 30 / INTERNSHIP 25 / MENTOR 15; từ DG-03, migration `V23__default_score_weights.sql` đặt lại thành LMS 30, EXAM 20, INTERNSHIP 25, MENTOR 25 khi chưa có admin nào sửa. CHECK chặn từng giá trị ngoài 0–100. Ràng buộc tổng bằng 100 kiểm ở API. |
| `change_logs(id, entity, entity_id, field, old_value, new_value, reason, admin_id, created_at)` | Chỉ thêm. `entity_id` kiểu text để ghi được cả khoá không phải UUID (ví dụ `LMS`). Nhật ký mẫu phiếu do assessment-service ghi qua `POST /internal/change-logs`. |
| `data_reports(id, user_id, evidence_id, evidence_title, skill_name, content, status, resolution, resolved_by, resolved_at, created_at)` | Nếu bằng chứng bị xoá (nguồn ngoài không còn bản ghi) thì `evidence_id` thành `NULL`, tên vẫn giữ ở `evidence_title`. CHECK: báo cáo đã đóng phải có `resolution`, `resolved_by`, `resolved_at`. |

`assessment-service`, `V3__admin_template_management.sql` (schema `assessment`): thêm `evaluation_criteria.sort_order` (thứ tự do ADMIN sắp; tiêu chí seed của DG-01 để 0 và vẫn xếp theo id). Bảng `evaluation_templates`, `evaluation_criteria` là của DG-01, NT-12 không tạo bảng mẫu phiếu riêng.

Sơ đồ quan hệ: [docs/database/erd.md](../database/erd.md).

## 3. Dùng chung với DG-01, DG-03

- **Mẫu phiếu (DG-01).** Lưu ở assessment-service. Mentor đọc mẫu đang bật ở `GET /api/v1/evaluation-templates`, ADMIN quản lý ở `/api/v1/admin/evaluation-templates` (cùng service). Điểm của phiếu đã chấm trỏ thẳng tới id tiêu chí, nên:
  - mẫu đã có phiếu (nháp hoặc đã nộp) không đổi được tiêu chí hay bối cảnh (409), chỉ đổi tên, vị trí, bật/tắt;
  - muốn đổi tiêu chí thì nhân bản thành mẫu mới rồi tắt mẫu cũ;
  - xoá mẫu đã có phiếu thì chỉ tắt.
- **Nhật ký một chỗ.** assessment-service ghi nhật ký vào `change_logs` của profile-service qua `POST /internal/change-logs` (khoá `X-Internal-Key` và token ADMIN chuyển tiếp; người sửa lấy từ token). Ghi nhật ký lỗi thì thay đổi rollback và API trả 503 `EXTERNAL_UNAVAILABLE`.
- **Trọng số (DG-03).** DG-03 đã dùng bảng `score_weights` ở profile-service (trọng số mặc định `30/20/25/25` từ V23). Việc gộp điểm đa nguồn theo trọng số nằm ở `CompositeScoreCalculator`, và `PUT /admin/score-weights` sau khi lưu sẽ tính lại mọi hồ sơ đồng bộ. Service khác đọc `GET /api/v1/score-weights` (MENTOR, STAFF, ADMIN), không đọc thẳng bảng. Xem chi tiết tại [DG-03-composite-badges.md](DG-03-composite-badges.md).

## 4. API

Qua gateway, có tiền tố `/api/v1`. Mọi `/admin/*` chỉ ADMIN được gọi. Vai trò khác nhận **403**, kể cả khi body sai định dạng: chặn ở tầng URL trong `common-core`, trước khi đọc body. Không có token thì nhận 401.

| Method | Đường dẫn | Ghi chú |
| --- | --- | --- |
| GET | `/admin/skills` | Gồm cả kỹ năng đã tắt. `inUse=true` nghĩa là đã có dữ liệu. |
| POST | `/admin/skills` | `{code, name, group, reason?}`. Mã được viết hoa; trùng mã trả 409. |
| PUT | `/admin/skills/{id}` | `{name, group, active?, reason?}`. Mã không đổi được; bỏ `active` thì giữ trạng thái hiện tại. |
| DELETE | `/admin/skills/{id}?reason=` | Đã có dữ liệu thì trả `{deleted:false, deactivated:true}`; chưa có thì xoá hẳn. |
| GET | `/admin/score-weights` | |
| PUT | `/admin/score-weights` | `{weights:[{source, weight}], reason?}`. Tổng khác 100 trả 400 `VALIDATION_ERROR`, `errors.weights`. |
| GET, POST | `/admin/evaluation-templates` | assessment-service. Body `{name, position?, context: INTERNSHIP\|INTERVIEW, active?, criteria:[{skillCode, description, weight}], reason?}`. 1–50 tiêu chí, mỗi kỹ năng một tiêu chí (400), tên trùng 409. GET kèm `inUse`. |
| GET, PUT, DELETE | `/admin/evaluation-templates/{id}` | PUT thay toàn bộ tiêu chí; mẫu `inUse` đổi tiêu chí hoặc bối cảnh trả 409. DELETE trả `{deleted, deactivated, message}`: mẫu `inUse` chỉ tắt. |
| GET, PUT | `/admin/profiles/{userId}` | PUT gồm các trường hồ sơ HS-02 kèm **`reason` bắt buộc**. Chỉ ghi nhật ký những trường thực sự đổi. |
| GET | `/admin/evidences?userId=` | Bằng chứng kỹ năng của một ứng viên. |
| PUT | `/admin/evidences/{id}` | `{score?, title?, reason}`, **`reason` bắt buộc**, `score` thang 0–100. Bằng chứng tự khai không sửa được (400). |
| GET | `/admin/data-reports?status=&page=&size=` | Kèm tên, email ứng viên và bằng chứng hiện tại. |
| PUT | `/admin/data-reports/{id}` | `{status: RESOLVED\|REJECTED, resolution}`. Báo cáo đã đóng thì trả 409. |
| GET | `/admin/change-logs?entity=&entityId=&from=&to=&page=&size=` | `from`, `to` dạng `yyyy-MM-dd`, tính theo giờ Việt Nam, gồm cả ngày `to`. |
| POST | `/me/data-reports` | Chỉ CANDIDATE. `{evidenceId, content}`. Bằng chứng của người khác trả 404. Mỗi bằng chứng chỉ có một báo cáo đang chờ (409). |
| GET | `/me/data-reports` | Báo cáo của tôi kèm kết quả. |
| GET | `/score-weights` | MENTOR, STAFF, ADMIN. Dành cho DG-03. (`GET /evaluation-templates` của mentor do assessment-service phục vụ.) |
| POST | `/internal/change-logs` | Nội bộ, gateway không mở. assessment-service ghi nhật ký mẫu phiếu; chỉ nhận `entity=EVALUATION_TEMPLATE`. |

**Sửa bằng chứng từ nguồn ngoài.** Bằng chứng sinh từ bản ghi đồng bộ (NT-05) được sửa ở bản ghi gốc, dùng cơ chế sửa tay của NT-05 (`manual_overrides`). Nhờ vậy lần đồng bộ sau không ghi đè. Điểm 0–100 được đổi sang thang của nguồn và làm tròn 2 chữ số thập phân. Một bản ghi gốc có thể ánh xạ sang nhiều kỹ năng (ví dụ JAVA01 sang Java 70% và SQL 30%), nên sửa ở đây đổi mọi bằng chứng sinh từ bản ghi đó.

**Thay đổi API HS-01 (chỉ thêm trường).**
- `GET /skills` và `skill` trong hồ sơ có thêm `active`. Danh mục vẫn trả cả kỹ năng đã tắt, để JD cũ có kỹ năng đó vẫn lưu lại được. Web lọc kỹ năng đã tắt khỏi ô chọn mới.
- Mỗi bằng chứng trong hồ sơ có thêm `id`, dùng để báo sai.
- `PUT /profiles/me/self-skills` từ chối kỹ năng đã tắt nếu ứng viên chưa khai trước đó.

OpenAPI: Swagger UI `http://localhost:8080/api/docs`. **profile-service**: nhóm **Quản trị (NT-12)**, **Báo dữ liệu sai (NT-12)**, **Cấu hình đánh giá (NT-12)**. **assessment-service**: nhóm **Quản trị mẫu phiếu đánh giá (NT-12)**.

## 5. Cách chạy

Giống [NT-05 mục 6](NT-05-dong-bo-du-lieu.md#6-cách-chạy). Cần Postgres, mock, identity-service (profile `dev`), profile-service, assessment-service (mẫu phiếu), company-service (form JD), gateway, web. Cách nhanh nhất: `powershell -ExecutionPolicy Bypass -File scripts/dev-up.ps1` rồi `cd web && npm run dev`.

```sh
docker compose --env-file .env -f infra/compose.yaml up -d postgres
cd mock && npm ci && npm start                                                                  # :9000
mvn -f server/pom.xml install -DskipTests
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8081
mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"    # :8082, migrate tới V17
mvn -f server/services/assessment-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev" # :8087, migrate tới V3
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"    # :8085
mvn -f server/api-gateway/pom.xml spring-boot:run                                                  # :8080
cd web && npm run dev -- --port 3000
```

Đăng nhập `http://localhost:3000/login`, tab **Qua LMS**, rồi chọn tài khoản theo vai trò:

| Vai trò | Tài khoản | Việc thử |
| --- | --- | --- |
| ADMIN | `admin1`, `lms-ad-001` | Nhóm menu **Danh mục** (Kỹ năng, Trọng số điểm, Mẫu phiếu đánh giá) và **Dữ liệu** (Báo dữ liệu sai, Lịch sử thay đổi) |
| Ứng viên | `candidate1`, `lms-sv-001` | **Hồ sơ**: mở một kỹ năng, mục Bằng chứng, nút **Báo dữ liệu sai** |
| HR | `hr1@rikkeijobs.test` / `Test@123`, tab Doanh nghiệp | Kiểm tra kỹ năng mới ở form JD (`/hr/jobs/new`, bước **Kỹ năng yêu cầu**) |

Ứng viên cần có bằng chứng: lần đầu mở hồ sơ, hệ thống tự đồng bộ từ mock (NT-05). Cũng có thể dùng STAFF (`lms-st-001`), vào **Đồng bộ dữ liệu**, bấm **Đồng bộ lại** cho `candidate1`.

Request mẫu: [NT-12.http](NT-12.http).

## 6. Dữ liệu mẫu

- **Trọng số:** LMS 30, EXAM 20, INTERNSHIP 25, MENTOR 25 (tổng 100; V23 đặt lại từ seed ban đầu 30/30/25/15 của V17 khi chưa ai sửa).
- **Mẫu phiếu:** 5 mẫu seed sau DG-02 — 2 mẫu của DG-01 ("Java Backend – Thực tập" (5 tiêu chí) và "Phỏng vấn kỹ thuật chung" (5 tiêu chí)) cùng 3 mẫu theo vị trí của V5 ("Frontend ReactJS – Thực tập" (5 tiêu chí), "Tester – Thực tập" (5 tiêu chí) và "Fullstack – Thực tập" (7 tiêu chí)), trọng số bằng nhau.
- **Kỹ năng:** 45 kỹ năng của HS-01 (19 mã gốc theo mentor và 26 mã thêm ở V20), tất cả đang bật.
- **Bằng chứng để thử báo sai và sửa:** `candidate1` sau khi đồng bộ có môn "Lập trình Java" 8,5/10, tức 85/100 ở kỹ năng Java.

## 7. Kịch bản nghiệm thu

| Tiêu chí | Cách kiểm | Kết quả |
| --- | --- | --- |
| Thêm kỹ năng mới thì xuất hiện ở form JD và hồ sơ | ADMIN vào **Kỹ năng**, **Thêm kỹ năng** `KOTLIN`. Danh mục `GET /skills` (form JD `/hr/jobs/new` và ô kỹ năng tự khai dùng chung) có ngay Kotlin. | Đạt |
| Lưu trọng số có tổng khác 100 thì báo lỗi | Ở **Trọng số điểm**, đổi LMS thành 40: trang báo "Thừa 10%"; bấm **Lưu trọng số**: hiện "Tổng trọng số phải bằng 100 (hiện tại: 110)". | Đạt |
| Sửa bằng chứng không nhập lý do thì bị chặn; có lý do thì `change_logs` ghi giá trị cũ và mới | Ở **Báo dữ liệu sai**, sửa điểm 85 thành 90 không lý do: hiện "Phải nhập lý do sửa". Nhập lý do thì lưu được, và Lịch sử thay đổi có dòng `score` 85 → 90 kèm lý do. | Đạt |
| Ứng viên báo sai thì admin thấy; xử lý xong ứng viên thấy kết quả | Ứng viên bấm **Báo dữ liệu sai**. ADMIN thấy báo cáo ở **Báo dữ liệu sai** (và khối báo cáo đang chờ ở Tổng quan), bấm **Đóng báo cáo**. Ứng viên thấy "Đã xử lý" kèm kết quả. | Đạt |
| Tắt kỹ năng đã có bằng chứng thì dữ liệu cũ còn nguyên | Ở **Kỹ năng**, ADMIN bấm **Tắt** rồi **Tắt kỹ năng** cho JAVA (kỹ năng có dữ liệu không có nút Xoá). Hồ sơ ứng viên vẫn còn kỹ năng Java với bằng chứng và điểm cũ. | Đạt |
| Token không phải ADMIN gọi `/admin/*` thì nhận 403 | API với token CANDIDATE, HR, MENTOR, STAFF đều trả 403. STAFF mở `/admin/skills` thì thấy trang 403. | Đạt |

Test tự động:
- profile-service `AdminApiTest`: 6 tiêu chí, nhật ký do assessment-service ghi qua API nội bộ, sửa hồ sơ, sửa bằng chứng từ nguồn ngoài giữ được qua lần tính lại.
- assessment-service `AdminTemplateApiTest`: 8 ca (thêm/sửa/xoá, mẫu đã có phiếu khoá tiêu chí và chỉ tắt, trùng kỹ năng, ghi nhật ký lỗi thì rollback, vai trò khác 403).
- Gateway: `ProfileAdminRouteIntegrationTest`, `AssessmentRouteIntegrationTest` (route `/admin/evaluation-templates` sang assessment-service).
- E2E trên stack dev: `web/e2e/nt12-admin-live.spec.ts` (6 tiêu chí qua giao diện, chụp ảnh mục 8): `NT12_LIVE=1 NT12_SCREENSHOT_DIR=../docs/api/screenshots/NT-12 npx playwright test nt12-admin-live`.

Lệnh chạy:

```sh
mvn -f server/pom.xml -pl services/profile-service,services/assessment-service,api-gateway -am test
```

## 8. Ảnh màn hình

| Màn | Ảnh |
| --- | --- |
| Kỹ năng (JAVA đã tắt, có dữ liệu) | ![](screenshots/NT-12/skills.png) |
| Trọng số tổng khác 100 | ![](screenshots/NT-12/weights-error.png) |
| Mẫu phiếu đánh giá | ![](screenshots/NT-12/templates.png) |
| Ứng viên báo dữ liệu sai | ![](screenshots/NT-12/candidate-report.png) |
| ADMIN xử lý báo sai, sửa bằng chứng | ![](screenshots/NT-12/reports.png) |
| Ứng viên thấy kết quả | ![](screenshots/NT-12/candidate-result.png) |
| Lịch sử thay đổi | ![](screenshots/NT-12/change-logs.png) |
| Màn hình hẹp | ![](screenshots/NT-12/mobile.png) |
| OpenAPI (Swagger) | ![](screenshots/NT-12/api-docs.png) |
