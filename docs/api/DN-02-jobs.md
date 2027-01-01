# DN-02 · JD: nhu cầu tuyển dụng theo vị trí, kỹ năng yêu cầu

| Mục | Giá trị |
| --- | --- |
| Mã task | DN-02 |
| Service | `company-service` (cổng 8085) qua `api-gateway`; đọc danh mục kỹ năng của `profile-service` (cổng 8082, `GET /skills`); tra email HR qua API nội bộ của `identity-service` (cổng 8081) |
| Frontend | `/hr/jobs` (danh sách), `/hr/jobs/new` (tạo), `/hr/jobs/{id}` (sửa hoặc chỉ xem) trong `web/src/app/(pages)/(app)/hr/jobs` |
| Phụ thuộc | DN-01, DN-05 (công ty, `company_hr`, `HrLockedFilter`), HS-01/HS-02 (danh mục 45 kỹ năng, `GET /skills`), UT-01 (hợp đồng `application-context`) |
| OpenAPI | [company-openapi.yaml](company-openapi.yaml) (tag `job`, `internal`) |
| Request mẫu | [DN-02.http](DN-02.http) |
| Thiết kế | [2026-11-17-dn-02-jobs-design.md](../superpowers/specs/2026-11-17-dn-02-jobs-design.md) |

## 1. Mục tiêu

- **HR** tạo, sửa, gửi duyệt, đóng JD của **đúng công ty mình**. Công ty lấy từ bảng `company_hr` theo `userId` của JWT; body không bao giờ quyết định `companyId`, `status`, `createdBy`, `reviewed*`, `rejectReason`.
- Kỹ năng yêu cầu chọn **từ danh mục** của profile-service, kèm **mức tối thiểu 1–100**, tách rõ **bắt buộc** (thiếu là không đạt) và **ưu tiên** (có thì cộng điểm). Đây là dữ liệu cho phần tính điểm khớp DN-06; DN-02 chỉ lưu.
- Văn bản tự do (mô tả, "Yêu cầu khác", quyền lợi) chỉ cho người đọc; yêu cầu ngoài danh mục (tiếng Nhật N3, Redis...) ghi vào "Yêu cầu khác".
- recruitment-service (UT-01) đọc ngữ cảnh JD qua `GET /internal/jobs/{jobId}/application-context`; company-service là producer thật của endpoint này.
- `jdCount` ở `GET /staff/companies` (DN-05) là số JD thật, mọi trạng thái trừ `DRAFT`.

Tiêu chí nghiệm thu:

1. JD không có kỹ năng bắt buộc → không gửi duyệt được.
2. Hạn nộp trong quá khứ hoặc lương min > max → báo lỗi.
3. hr1 sửa JD của công ty B → 404.
4. Sửa JD đã duyệt → trạng thái về `PENDING`.
5. Lưu được JD loại `INTERNSHIP` (TT-02 dùng).
6. PR vào `test`, tiêu đề bắt đầu `[DN-02]`, có cách chạy, dữ liệu mẫu, ảnh màn hình; OpenAPI có endpoint mới; làm đủ DB, BE, FE.

Ngoài phạm vi: duyệt / trả lại JD và màn "Duyệt JD" (UI-01 + DN-07); trang việc làm và chi tiết JD cho ứng viên `GET /public/jobs**` (UI-01); lọc, điểm khớp, sắp xếp và lượt xem JD (`job_views`) ở [DN-04](DN-04-job-board.md); tính điểm khớp `GET /jobs/{id}/match/{userId}` (DN-06); STAFF/ADMIN sửa JD hộ; trạng thái "Tạm dừng".

## 2. Cơ sở dữ liệu

Schema `company`, migration `V3__jobs.sql` (V1, V2 của DN-01/DN-05 giữ nguyên) và `V12__job_branch.sql` (thêm cột `jobs.branch_id` nullable, FK `fk_jobs_branch` tới `company_branch(id)` và chỉ mục `idx_jobs_branch`; không backfill, JD cũ để `NULL`). SQL chạy được trên cả PostgreSQL và H2 `MODE=PostgreSQL`, không ghi tên schema. Sơ đồ ở [erd.md](../database/erd.md).

### `jobs`

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `id` | UUID, PK | |
| `company_id` | UUID, NOT NULL, FK → `companies.id` | index `idx_jobs_company_status_updated (company_id, status, updated_at)` cho danh sách của HR và đếm `jdCount` |
| `title` | VARCHAR(255), NOT NULL | ví dụ "Junior Backend Developer (Java/Spring Boot)" |
| `position` | VARCHAR(255) | tên vị trí ngắn |
| `level` | VARCHAR(10) | CHECK `INTERN`, `FRESHER`, `JUNIOR`, `MIDDLE`, `SENIOR` |
| `type` | VARCHAR(12) | CHECK `FULLTIME`, `PARTTIME`, `INTERNSHIP` |
| `quantity` | INTEGER | CHECK `>= 1` |
| `city` / `address` | VARCHAR(100) / VARCHAR(255) | `city` là chuỗi hiển thị do hệ thống ghép từ tên các tỉnh của JD (`job_provinces`) theo thứ tự danh mục, ví dụ "Hà Nội, Đà Nẵng"; `address` là dữ liệu cũ chỉ đọc (JD tạo trước UI-02) |
| `branch_id` | UUID, FK → `company_branch.id` | dữ liệu cũ chỉ đọc (`V12__job_branch.sql`), index `idx_jobs_branch`; JD mới luôn `NULL`, request không còn nhận `branchId` |
| `work_mode` | VARCHAR(10) | CHECK `ONSITE`, `REMOTE`, `HYBRID` |
| `salary_min`, `salary_max` | BIGINT | VND, `>= 0`, CHECK `salary_min <= salary_max` khi có cả hai; để trống = thoả thuận |
| `description`, `requirements`, `benefits` | TEXT | `requirements` là "Yêu cầu khác"; lưu HTML tối giản đã lọc hoặc văn bản thuần cũ (xem mục 3) |
| `images` | JSONB, NOT NULL, mặc định `[]` | URL ảnh của JD theo thứ tự hiển thị, tối đa 8; `[0]` là ảnh đại diện (`coverImage`) (`V18__job_images.sql`, mặc định `JSON_ARRAY()`) |
| `deadline` | DATE | ngày cuối nhận hồ sơ theo giờ `Asia/Ho_Chi_Minh`, nhận hết ngày đó |
| `status` | VARCHAR(10), NOT NULL, mặc định `DRAFT` | CHECK `DRAFT`, `PENDING`, `APPROVED`, `REJECTED`, `CLOSED` |
| `reviewed_by`, `reviewed_at`, `reject_reason` | UUID, TIMESTAMPTZ, VARCHAR(1000) | cán bộ duyệt / trả lại / đóng ghi vào đây (DN-07) |
| `created_by` | UUID, NOT NULL | userId của HR tạo |
| `created_at`, `updated_at` | TIMESTAMPTZ | |
| `version` | BIGINT, NOT NULL, mặc định 0 | `@Version` chống ghi đè đồng thời, không đưa ra DTO |

Các cột nội dung để NULL được vì bản nháp chỉ bắt buộc `title`; điều kiện đầy đủ kiểm ở bước gửi duyệt.

### `job_skills`

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `job_id` | UUID, NOT NULL, FK → `jobs.id` ON DELETE CASCADE | PK `(job_id, skill_id)` |
| `skill_id` | UUID, NOT NULL | `skills.id` của profile-service, **không** có khoá ngoại chéo schema |
| `required` | BOOLEAN, NOT NULL | `true` bắt buộc, `false` ưu tiên |
| `min_score` | INTEGER, NOT NULL | CHECK `BETWEEN 1 AND 100` |

`min_score` là 1–100 (không phải 0–100): UT-02 coi `minScore <= 0` trong kết quả điểm khớp là lỗi hợp đồng (502 `MATCH_CONTRACT_ERROR`). API, zod và thanh trượt cùng giới hạn này. Tối đa 20 kỹ năng mỗi JD.

## 3. API

Qua gateway `http://localhost:8080/api/v1` (gateway có thêm `/api/v1/jobs/**` trong route `company`, `StripPrefix=2`; `/api/v1/companies/**` đã có từ DN-01). Thành công trả thẳng DTO, lỗi là `{code, message, errors?}`. Đặc tả đầy đủ: [company-openapi.yaml](company-openapi.yaml).

**Cập nhật DN-07 / UI-01** ([DN-07-job-review.md](DN-07-job-review.md)): mọi endpoint JD của HR **giữ nguyên đường dẫn DN-02**, gồm `GET /jobs/{id}`. Trang việc làm công khai của UI-01 nằm ở `GET /public/jobs`, `GET /public/jobs/{id}` nên không tranh chấp với `/jobs/**` của HR. (Bản nháp DN-07 từng dời chi tiết của HR sang `GET /companies/me/jobs/{id}`; quyết định đó đã huỷ, đường đó không còn tồn tại.) Cán bộ duyệt / trả lại / đóng JD bằng `/staff/jobs/**`.

| Endpoint | Vai trò | Thành công | Lỗi chính |
| --- | --- | --- | --- |
| `GET /companies/me/jobs?status=&page=1&size=20` | `HR` | 200 `PageResponse<JobSummary>` (`id, title, level, status, deadline, updatedAt, requiredSkillCount, rejectReason`), mới cập nhật trước | 400 `BAD_REQUEST` (page/size/status sai), 404 (HR chưa có công ty) |
| `GET /companies/me/jobs/summary` | `HR` | 200 `{total, byStatus: {DRAFT, PENDING, APPROVED, REJECTED, CLOSED}, expiringSoon}` | 404 (HR chưa có công ty) |
| `POST /jobs` | `HR` | 201 `JobResponse`, `DRAFT` | 400 `VALIDATION_ERROR`, 403 `COMPANY_LOCKED`, 404 `NOT_FOUND`, 503 `EXTERNAL_UNAVAILABLE` |
| `GET /jobs/{id}` | `HR` | 200 `JobResponse` | 404 `NOT_FOUND` |
| `PUT /jobs/{id}` | `HR` | 200 `JobResponse` | 400, 403 `COMPANY_LOCKED`, 404, 409 `JOB_NOT_EDITABLE` / `CONFLICT`, 503 |
| `PUT /jobs/{id}/skills` (body là mảng) | `HR` | 200 `JobResponse` | như `PUT /jobs/{id}` |
| `POST /jobs/{id}/submit` | `HR` | 200 `JobResponse`, `PENDING` | 400 `VALIDATION_ERROR` (liệt kê mọi lỗi), 403, 404, 409 `INVALID_JOB_STATUS` |
| `POST /jobs/{id}/close` | `HR` | 200 `JobResponse`, `CLOSED` | 403, 404, 409 `INVALID_JOB_STATUS` |

Mọi endpoint còn có 401 `UNAUTHORIZED`, 401 `ACCOUNT_DISABLED` (HR bị cán bộ khoá, hoặc từ DN-07 công ty của HR đang bị khoá, `HrLockedFilter`), 403 `FORBIDDEN` (token STAFF/ADMIN/CANDIDATE), 403 `MUST_CHANGE_PASSWORD`. Id trên đường dẫn không phải UUID, JSON hỏng, enum sai giá trị → 400 `BAD_REQUEST` (không có `errors`).

Quyền:

- `@PreAuthorize(Roles.HR)` trên từng method (không đặt ở mức class), kể cả `GET /jobs/{id}`. Trang việc làm công khai của UI-01 dùng tiền tố riêng `/public/**` nên `/jobs/**` vẫn là của HR.
- JD của công ty khác và id không tồn tại cho **cùng một** 404 `NOT_FOUND` "Không tìm thấy JD" (lọc bằng `findByIdAndCompanyId`).
- Công ty `LOCKED` (từ DN-07): HR của công ty bị khoá nhận 401 `ACCOUNT_DISABLED` "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng" ở **mọi** endpoint, kể cả `GET` (`HrLockedFilter` chạy trước controller). Trước DN-07 là `GET` 200 và ghi 403 `COMPANY_LOCKED`; nhánh 403 còn giữ trong code làm lớp phòng thủ thứ hai.

**Phân biệt với DN-03:** `GET /companies/me/jobs/summary` đếm **JD theo trạng thái JD**. DN-03 thêm `GET /companies/me/jobs/application-stats` đếm **đơn ứng tuyển theo trạng thái đơn** cho từng JD — hai endpoint khác nhau, không thay thế nhau. Xem [DN-03](DN-03-candidate-sourcing.md).

Hai trường mới của `JobSummary` (làm lại giao diện DN-05): `requiredSkillCount` là số kỹ năng bắt buộc của JD; `rejectReason` chỉ khác `null` khi `REJECTED`. `GET /companies/me/jobs/summary` đếm JD của công ty theo trạng thái (đủ 5 khoá, trạng thái không có JD là 0); `expiringSoon` là số JD `APPROVED` có hạn nộp từ hôm nay đến hôm nay + 7 ngày (tính theo giờ Việt Nam). HR của công ty `LOCKED` nhận 401 như mọi endpoint khác (DN-07).

Body `JobRequest`: `title` (bắt buộc), `position`, `level`, `type`, `quantity`, `provinceCodes` (mảng mã tỉnh/thành lấy từ `GET /companies/provinces`; lưu nháp được để trống, gửi duyệt cần ít nhất một), `workMode`, `salaryMin`, `salaryMax`, `description`, `requirements`, `benefits`, `deadline` (`yyyy-MM-dd`), `skills` tuỳ chọn `[{skillId, required, minScore}]`.

- `PUT /jobs/{id}` thay **toàn bộ** thông tin chung: field không gửi hoặc `null` bị xoá (trừ `title`). Chuỗi rỗng hoặc chỉ có khoảng trắng ở trường tuỳ chọn lưu thành `null`.
- `skills` có mặt (kể cả `[]`) → thay toàn bộ kỹ năng **trong cùng transaction** với thông tin chung; vắng mặt → giữ nguyên. Frontend luôn lưu bằng **một** lời gọi `POST /jobs` hoặc `PUT /jobs/{id}` kèm `skills`, để JD `APPROVED` không bị hai lần đổi trạng thái và không lưu dở dang khi profile-service lỗi.
- Có `skills` thì company-service gọi `GET ${PROFILE_SERVICE_URL}/skills`, chuyển tiếp header `Authorization` của HR (RestClient, timeout kết nối/đọc 5 giây, không thử lại, không cache). profile-service tắt, timeout hoặc lỗi → 503 `EXTERNAL_UNAVAILABLE` "Không kiểm tra được danh mục kỹ năng, vui lòng thử lại.", trước khi ghi nên JD không đổi.

Ảnh của JD (`images`), cùng quy tắc với ảnh công ty ở [DN-01 mục 3](DN-01-company-hr.md#3-api):

- `POST /jobs` và `PUT /jobs/{id}` nhận `images`: mảng URL theo thứ tự hiển thị, phần tử đầu là ảnh đại diện. `PUT` không gửi `images` (hoặc `null`) thì giữ nguyên ảnh đang lưu, `[]` thì xoá hết (ngoại lệ của quy tắc thay toàn bộ ở trên).
- Tối đa 8 ảnh; mỗi URL không rỗng, tối đa 500 ký tự, không trùng; chỉ nhận URL Cloudinary của hệ thống có đuôi `jpg`, `jpeg` hoặc `png` (ví dụ `https://res.cloudinary.com/<cloud>/image/upload/v1/rikkei-jobs/intro/a.png`), không chứa `..`. URL đã có sẵn trên JD và được gửi lại không kiểm lại host và định dạng. Vi phạm → 400 `VALIDATION_ERROR`, `errors.images`.
- Ảnh được tải lên qua `POST /companies/images/sign` (xem [DN-01 mục 3](DN-01-company-hr.md#3-api)); backend chỉ lưu URL.
- Mọi `PUT /jobs/{id}` lên JD `APPROVED`, kể cả chỉ đổi ảnh, đưa JD về `PENDING` sau khi qua kiểm tra gửi duyệt. Lỗi ảnh được kiểm trước khi ghi nên JD không đổi.
- Trang công khai: `GET /public/jobs` trả `coverImage` (= `images[0]`, `null` khi JD không có ảnh) trên mỗi JD; `GET /public/jobs/{id}` trả `images` đầy đủ theo thứ tự hiển thị.

Quy tắc địa điểm (`provinceCodes`), thay cho quy tắc gắn chi nhánh cũ:

1. **Lưu (`POST /jobs`, `PUT /jobs/{id}`):** JD chọn **nhiều tỉnh/thành** bằng `provinceCodes`; backend lưu mỗi tỉnh một dòng `job_provinces` (`V15__job_provinces.sql`) và ghép `city` từ tên các tỉnh, nối bằng `", "` theo thứ tự danh mục. `city`, `address`, `branchId` gửi trong body bị bỏ qua. Mã không có trong danh mục → 400 `VALIDATION_ERROR`, `errors.provinceCodes`: `"Tỉnh/thành không hợp lệ"`. `PUT /jobs/{id}` thay toàn bộ tỉnh; thiếu hoặc rỗng là xoá hết tỉnh.
2. **Bỏ chi nhánh khỏi JD:** chi nhánh không còn là một phần của JD. `branchId` và `branchName` trong `JobResponse` chỉ là dữ liệu cũ, chỉ đọc (để luồng offer còn dữ liệu).
3. **Gỡ chi nhánh khi sửa tỉnh:** khi `PUT /jobs/{id}` làm tập tỉnh mới **không chứa** tỉnh của chi nhánh JD đang gắn thì backend tự gỡ chi nhánh (`branch_id = NULL`). Chi nhánh chưa rõ tỉnh (`province_code` null) thì giữ nguyên.
4. **Gửi duyệt và sửa JD `APPROVED`:** `POST /jobs/{id}/submit` và sửa JD `APPROVED` (gồm `PUT /jobs/{id}` và `PUT /jobs/{id}/skills`) cần ít nhất một tỉnh, nếu không là 400 `errors.provinceCodes`: `"Vui lòng chọn ít nhất một tỉnh/thành"`. Lưu nháp không bắt buộc tỉnh.
5. **Tìm việc công khai:** `GET /public/jobs?provinceCode=HA_NOI` lọc JD có tỉnh đó (khớp đúng mã), kết hợp AND với các bộ lọc khác. Bộ lọc `city` cũ (khớp một phần theo chuỗi) vẫn còn.

Quy tắc nội dung HTML cho `description`, `requirements`, `benefits` (UI-02):

1. **Thẻ cho phép và lọc trước khi lưu:** nhận HTML tối giản gồm `p, br, strong, em, ul, ol, li, a` (thuộc tính `href` chỉ nhận giao thức `http`, `https`, `mailto`; server tự thêm `rel="noopener noreferrer"`). Server lọc bằng `HtmlSanitizer` trước khi lưu; thẻ lạ, script hoặc thuộc tính không hợp lệ bị loại bỏ. Nếu sau khi lọc không còn chữ hiển thị (chỉ có thẻ rỗng, khoảng trắng hoặc `&nbsp;`) thì lưu thành `null`.
2. **Tương thích văn bản thuần cũ:** chuỗi không bắt đầu bằng thẻ HTML (văn bản thuần) vẫn hợp lệ và được giữ nguyên khi lưu/đọc.
3. **Giới hạn độ dài:** tính theo **văn bản thuần** (bỏ thẻ HTML, giải mã thực thể cơ bản) cộng trần cứng **50.000** ký tự cho chuỗi HTML thô của mỗi trường:
   - `description`: tối đa **5.000** ký tự văn bản thuần, trần HTML thô **50.000** ký tự (`errors.description`: `"Tối đa 5000 ký tự"`).
   - `requirements`: tối đa **3.000** ký tự văn bản thuần, trần HTML thô **50.000** ký tự (`errors.requirements`: `"Tối đa 3000 ký tự"`).
   - `benefits`: tối đa **3.000** ký tự văn bản thuần, trần HTML thô **50.000** ký tự (`errors.benefits`: `"Tối đa 3000 ký tự"`).
   - Vượt giới hạn văn bản thuần hoặc trần HTML thô trả 400 `VALIDATION_ERROR` kèm `errors.<trường>`. (Mô tả công ty `description` trong API công ty dùng cùng bộ lọc, giới hạn **3.000** ký tự văn bản thuần và trần HTML thô **50.000** ký tự, lỗi `errors.description`.)
4. **Kiểm tra ở bước gửi duyệt (và sửa JD `APPROVED`):** `description` chỉ có thẻ rỗng (ví dụ `<p></p>`, `<p>&nbsp;</p>`, `<p><br></p>`) bị coi là thiếu → 400 `VALIDATION_ERROR`, `errors.description`: `"Không được để trống"`.
5. **Dữ liệu cũ dài hơn giới hạn:** giới hạn độ dài này được áp lên **mọi lần lưu**, kể cả khi sửa JD/công ty tạo trước khi có giới hạn. Nếu một trường cũ dài hơn mức cho phép, mọi lần `PUT` (dù chỉ đổi trường khác) sẽ bị 400 cho tới khi nội dung trường đó được cắt xuống dưới giới hạn. Nếu gặp nhiều, cân nhắc nới giới hạn thay vì bắt người dùng tự cắt.

Ví dụ request `POST /jobs` có nội dung HTML:

```json
{
  "title": "Junior Backend Developer (Java/Spring Boot)",
  "position": "Backend Developer",
  "level": "JUNIOR",
  "type": "FULLTIME",
  "quantity": 2,
  "provinceCodes": ["HA_NOI", "DA_NANG"],
  "workMode": "HYBRID",
  "deadline": "2027-01-31",
  "description": "<p>Phát triển dịch vụ <strong>Spring Boot</strong> cho nền tảng tuyển dụng.</p><ul><li>Thiết kế API REST và tối ưu truy vấn SQL</li><li>Phối hợp đánh giá mã nguồn theo nhóm</li></ul>",
  "requirements": "<p>Ưu tiên <em>tiếng Nhật N3</em> hoặc có kinh nghiệm Docker.</p>",
  "benefits": "<p>Xem chi tiết phúc lợi tại <a href=\"https://rikkei.vn/careers\">trang tuyển dụng</a>.</p>"
}
```

`JobResponse`: `id, companyId, title, position, level, type, quantity, city, address, provinces, branchId, branchName, workMode, salaryMin, salaryMax, description, requirements, benefits, images, deadline, status, rejectReason, reviewedAt, createdAt, updatedAt, skills`. `provinces` là mảng `[{code, name}]` theo thứ tự danh mục (`[]` khi chưa chọn); `city` là chuỗi hiển thị do hệ thống ghép; `address`, `branchId` và `branchName` là dữ liệu cũ chỉ đọc, `null` với JD mới. `description`, `requirements`, `benefits` trả HTML tối giản đã lọc (hoặc văn bản thuần cũ). `rejectReason` chỉ khác `null` khi `REJECTED`. `images` là mảng URL ảnh của JD (`[]` khi chưa có), theo thứ tự hiển thị. `skills` sắp bắt buộc trước rồi `minScore` giảm dần; backend không trả tên kỹ năng, frontend ghép với danh mục `GET /skills`.

### Kiểm tra dữ liệu

Lỗi quy tắc nghiệp vụ → 400 `VALIDATION_ERROR`, message "Dữ liệu không hợp lệ", `errors` là map field → thông báo tiếng Việt.

| Mức | Khi nào | Điều kiện |
| --- | --- | --- |
| Mọi lần lưu | `POST /jobs`, `PUT /jobs/{id}` | `title` không rỗng, ≤ 255; `quantity >= 1`; `salaryMin`, `salaryMax >= 0`; `salaryMin <= salaryMax` khi có cả hai (`errors.salaryMax`); `deadline >= hôm nay` theo `Asia/Ho_Chi_Minh` (`errors.deadline`, áp dụng cả khi lưu nháp); độ dài chuỗi theo cột; nội dung HTML `description` ≤ 5.000, `requirements` ≤ 3.000, `benefits` ≤ 3.000 ký tự văn bản thuần và trần HTML thô 50.000 ký tự (`errors.description`, `errors.requirements`, `errors.benefits`), server lọc trước khi lưu; ảnh `images` đúng quy tắc mục 3 (`errors.images`); mọi mã trong `provinceCodes` có trong danh mục (`errors.provinceCodes` `"Tỉnh/thành không hợp lệ"`) |
| Kỹ năng | `skills` trong `POST`/`PUT`, hoặc `PUT /jobs/{id}/skills` | tối đa 20, không trùng `skillId`, `minScore` nguyên 1–100, `required` không null, mọi `skillId` có trong danh mục (`errors.skills` hoặc `errors["skills[i].minScore"]`); mảng rỗng hợp lệ |
| Gửi duyệt | `submit`, và mọi lần sửa JD `APPROVED` (gồm `PUT /jobs/{id}/skills`) | đủ `title`, `position`, `level`, `type`, `quantity`, ít nhất một tỉnh (`errors.provinceCodes` `"Vui lòng chọn ít nhất một tỉnh/thành"`), `workMode`, `deadline`, `description` (chỉ có thẻ HTML rỗng hoặc khoảng trắng/`&nbsp;` bị coi là thiếu, `errors.description` `"Không được để trống"`); `deadline >= hôm nay`; lương đúng quy tắc trên; ≥ 1 kỹ năng `required = true` (`errors.skills` "Cần ít nhất một kỹ năng bắt buộc"); không còn ràng buộc chi nhánh. `errors` liệt kê **mọi** điều kiện sai cùng lúc |

"Hôm nay" lấy từ bean `Clock` theo giờ Việt Nam: lúc 23:30 UTC ngày 17/11 (06:30 ngày 18/11 giờ VN) thì hạn nộp 17/11 đã là quá khứ.

### Mã lỗi mới (`CompanyErrorCode`) và lỗi tỉnh/thành

| Mã | HTTP | Khi nào |
| --- | --- | --- |
| `JOB_NOT_EDITABLE` | 409 | sửa (`PUT /jobs/{id}`, `PUT /jobs/{id}/skills`) JD đang `PENDING` hoặc `CLOSED` — "JD đang chờ duyệt hoặc đã đóng, không sửa được" |
| `INVALID_JOB_STATUS` | 409 | `submit` khi JD không ở `DRAFT`/`REJECTED` (kể cả bấm gửi duyệt lần hai), `close` khi JD không ở `APPROVED` |
| `VALIDATION_ERROR` | 400 | `errors.provinceCodes`: `"Tỉnh/thành không hợp lệ"` (mã không có trong danh mục khi lưu); `"Vui lòng chọn ít nhất một tỉnh/thành"` (gửi duyệt / sửa JD `APPROVED` khi JD chưa có tỉnh); `errors.description` / `errors.requirements` / `errors.benefits`: `"Tối đa 5000 ký tự"` / `"Tối đa 3000 ký tự"` khi vượt giới hạn văn bản thuần hoặc trần HTML thô 50.000 ký tự; `errors.description`: `"Không được để trống"` khi gửi duyệt hoặc sửa JD `APPROVED` mà mô tả rỗng hoặc chỉ có thẻ HTML rỗng |

Xung đột `@Version` (hai lần lưu cùng lúc) → 409 `CONFLICT`. Lưu chỉ kỹ năng cũng tăng `version` của JD.

### API nội bộ cho UT-01 (không qua gateway)

`GET http://localhost:8085/internal/jobs/{jobId}/application-context`, header `X-Internal-Key` = `INTERNAL_SERVICE_KEY` (mặc định `dev-internal-key`). Gateway **không** có route `/internal/**`. company-service có `InternalKeyFilter` riêng (so hằng thời gian; khoá cấu hình rỗng từ chối tất cả); JWT không áp dụng và không thay được khoá. Hợp đồng đúng như UT-01 đã dựng (record `JobApplicationContext` của recruitment-service, [ut01-dependencies-openapi.yaml](ut01-dependencies-openapi.yaml)):

```json
{
  "jobId": "00000000-0000-0000-0003-000000000003", "companyId": "00000000-0000-0000-0000-0000000000a1",
  "jobTitle": "Thực tập sinh Tester", "companyName": "Công ty A", "status": "APPROVED",
  "deadline": "2027-01-03T00:00:00+07:00", "companyLocked": false, "hrEmails": ["hr1@rikkeijobs.test"]
}
```

(Ví dụ khi seed ngày 18/11/2026: hạn nộp 02/01/2027 → `deadline` 00:00 ngày 03/01/2027 giờ Việt Nam.)

- `deadline` = 00:00 **ngày kế tiếp** ngày hạn nộp theo giờ Việt Nam, vì UT-01 so `deadline.isAfter(now)`. JD chưa có hạn nộp (chỉ `DRAFT`) trả `createdAt` để không bao giờ "còn hạn".
- `companyLocked` = `companies.status = LOCKED`.
- `hrEmails`: HR của công ty có `company_hr.locked_at IS NULL` và `status = ACTIVE` ở identity, tra theo lô qua `POST /internal/users/lookup`. Không có HR → `[]`. identity lỗi → 503 `EXTERNAL_UNAVAILABLE`.
- Thiếu/sai khoá → 401 `INVALID_SERVICE_KEY`; JD không tồn tại → 404; `jobId` không phải UUID → 400. Không ghi `job_views`.

## 4. Vòng đời

```text
DRAFT ──submit──▶ PENDING ──(cán bộ duyệt, DN-07)──▶ APPROVED ──close (HR, hoặc cán bộ có lý do)──▶ CLOSED
                     ▲         └──(cán bộ trả lại có lý do, DN-07)──▶ REJECTED
                     │                                   │
                     └──────────── sửa rồi submit ───────┘
APPROVED ──HR sửa (PUT /jobs/{id} hoặc PUT /jobs/{id}/skills), qua kiểm tra như submit──▶ PENDING
APPROVED ──hết hạn nộp (job tự đóng 00:05 hằng ngày, DN-07)──▶ CLOSED
```

| Trạng thái | Sửa | `submit` | `close` |
| --- | --- | --- | --- |
| `DRAFT` | được, giữ `DRAFT` | → `PENDING` | 409 `INVALID_JOB_STATUS` |
| `REJECTED` | được, giữ `REJECTED` | → `PENDING`, xoá `rejectReason` | 409 |
| `APPROVED` | được, **chuyển `PENDING`** sau khi qua kiểm tra gửi duyệt (không đạt → 400, JD vẫn `APPROVED`); giữ `reviewedBy/At` cũ | 409 | → `CLOSED` |
| `PENDING` | 409 `JOB_NOT_EDITABLE` | 409 | 409 |
| `CLOSED` | 409 `JOB_NOT_EDITABLE` | 409 | 409 |

Trong lúc chờ duyệt lại sau khi sửa JD `APPROVED`, `application-context` trả `status = PENDING` nên UT-01 tự chặn đơn mới; đơn đã nộp trước đó không bị ảnh hưởng.

## 5. Giao diện

- **`/hr/jobs`** (bảng tin JD, làm lại ở DN-05): tiêu đề "JD của <tên công ty>", nút "+ Tạo JD"; 6 thẻ trạng thái Tất cả / Nháp / Chờ duyệt / Đang tuyển / Bị trả lại / Đã đóng, số lấy từ `GET /companies/me/jobs/summary`, thẻ Đang tuyển ghi thêm "N sắp hết hạn"; bấm thẻ lọc bằng `?status=` (gọi `GET /companies/me/jobs?status=`). Mỗi dòng có tiêu đề kèm dòng phụ (số kỹ năng bắt buộc, hoặc lý do trả lại với JD `REJECTED`), cấp độ, hạn nộp dạng "còn N ngày" (đỏ khi còn ≤ 7 ngày), nhãn trạng thái, thời điểm cập nhật và menu ⋯ (Sửa / Gửi duyệt / Đóng JD / Xem, tuỳ trạng thái); phân trang. Bấm dòng `DRAFT`/`REJECTED`/`APPROVED` mở form sửa, `PENDING`/`CLOSED` mở chế độ chỉ xem. Công ty bị khoá: banner, ẩn "+ Tạo JD".
- **Form 2 bước** (`/hr/jobs/new`, `/hr/jobs/{id}`), có thẻ "Xem trước như ứng viên" cập nhật theo dữ liệu đang nhập (cột bên phải từ 1280px, thu gọn được ở màn hẹp hơn) và thanh nút dính đáy màn hình: "1. Thông tin chung" → "2. Kỹ năng yêu cầu", chuyển bước không gọi API. JD `REJECTED` có banner đỏ "Lý do trả lại: …" ở cả hai bước.
  - Bước 1: Tiêu đề; Vị trí · Cấp độ · Loại hình; Lương từ · đến · Hình thức; Thành phố · Địa chỉ · Số lượng · Hạn nộp; Mô tả; Yêu cầu khác · Quyền lợi. Dấu sao nghĩa là bắt buộc **khi gửi duyệt**; lưu nháp chỉ cần Tiêu đề.
  - **Lưu ý (UI-02):** mô tả ô "Chi nhánh" và ô Thành phố · Địa chỉ ngay dưới đây là của giao diện cũ; form mới chọn nhiều tỉnh/thành bằng `provinceCodes` và không còn chọn chi nhánh (hợp đồng API ở mục 3).
  - **Ô "Chi nhánh"** (id `job-branchId`, nằm giữa dòng Lương/Hình thức và dòng Thành phố · Địa chỉ; backend xem [quy tắc gắn chi nhánh](#3-api)):
    - Khi nào hiện: công ty có ít nhất một chi nhánh (kể cả chỉ có chi nhánh ngừng hoạt động) **hoặc** JD đang gắn chi nhánh. Nhãn là "Chi nhánh \*" khi công ty có chi nhánh `ACTIVE`, còn lại là "Chi nhánh" (không dấu sao). Danh sách chi nhánh lấy từ `GET /companies/me/branches`.
    - Khi công ty chưa có chi nhánh nào và JD chưa gắn chi nhánh, ô ẩn đi; **sau khi danh sách chi nhánh đã tải xong** mới hiện dòng gợi ý "Công ty chưa có chi nhánh. Thêm chi nhánh ở tab Chi nhánh trong Hồ sơ công ty để chọn địa điểm nhanh." với liên kết "Hồ sơ công ty" tới `/hr/company`. Đang tải thì chưa hiện gì, và Thành phố · Địa chỉ nhập tay như cũ.
    - Danh sách lựa chọn: "Chưa chọn" rồi các chi nhánh `ACTIVE` dạng `tên · thành phố`. Chi nhánh `INACTIVE` không có trong danh sách, **trừ** chi nhánh JD đang gắn: hiện thêm một mục không chọn lại được ghi "<tên> (đã ngừng hoạt động)" (lấy tên từ danh sách chi nhánh, thiếu thì dùng `branchName` của JD), kèm cảnh báo vàng "Chi nhánh này đã ngừng hoạt động. Chọn chi nhánh khác trước khi gửi duyệt." Vẫn lưu nháp được khi giữ nguyên chi nhánh đó.
    - Chọn chi nhánh `ACTIVE`: Thành phố và Địa chỉ **tự điền** từ chi nhánh và chuyển sang chỉ đọc, kèm dòng "Lấy từ chi nhánh đã chọn." dưới Thành phố. Chọn lại "Chưa chọn": hai ô mở khoá sửa tay được và **giữ nguyên giá trị đang có**, lưu nháp gửi `branchId: null`. JD mở sẵn hiển thị `city`/`address` đã lưu trong JD (bản chụp); form vẫn gửi `city`/`address` nhưng khi có `branchId` backend bỏ qua và chỉ chụp lại từ chi nhánh khi đổi sang chi nhánh khác (giữ nguyên chi nhánh thì giữ nguyên bản chụp).
    - Kiểm tra trước khi gửi, **chỉ** ở "Gửi duyệt" và "Lưu và gửi duyệt lại" (hàm `submitIssues` trong `web/src/schemas/job.schema.ts`, gọi kèm danh sách chi nhánh): công ty có chi nhánh `ACTIVE` mà chưa chọn → "Vui lòng chọn chi nhánh"; chi nhánh đang chọn không còn `ACTIVE` → "Chi nhánh đã ngừng hoạt động, vui lòng chọn chi nhánh khác". Hai câu này trùng backend (mục [Kiểm tra dữ liệu](#kiểm-tra-dữ-liệu), mức "Gửi duyệt"), hiện dưới ô Chi nhánh và chặn trước khi gọi API (không `POST`/`PUT`/`submit`, không mở hộp xác nhận gửi duyệt lại). Lưu nháp không bắt buộc chi nhánh. Nếu danh sách chi nhánh chưa tải được thì client **không chặn**, backend vẫn kiểm tra và lỗi `errors.branchId` trả về cũng hiện dưới ô này.
  - Bước 2: ô "Thêm kỹ năng…" lọc trong danh mục; hai khối **Bắt buộc** (đỏ, "thiếu là không đạt") và **Ưu tiên** (xanh, "có thì cộng điểm"); mỗi dòng có thanh trượt 1–100 (vạch 40/70/85, nhãn "70 · Tốt"), nút chuyển khối, nút xoá. Kỹ năng mới vào khối Bắt buộc, mặc định 40.
  - **Lưu nháp** ở cả hai bước (lần đầu `POST /jobs`, sau đó `PUT /jobs/{id}`, luôn kèm `skills`); **Gửi duyệt** ở bước 2 (lưu rồi `submit`). Lỗi `VALIDATION_ERROR` hiện theo từng trường và chuyển về bước có lỗi (`skills` → bước 2). Khi đang lưu, form và các nút bị khoá.
  - JD `APPROVED`: nút "Lưu và gửi duyệt lại" kèm hộp xác nhận "JD sẽ chuyển về Chờ duyệt, ứng viên tạm thời không thấy JD cho tới khi được duyệt lại."; nút **Đóng JD** kèm xác nhận. JD `PENDING`/`CLOSED`: mọi ô chỉ đọc, ẩn nút lưu/gửi; `PENDING` ghi "JD đang chờ duyệt, không sửa được".

## 6. Cách chạy

Cần Docker (Postgres, MailHog), Java 21 + Maven, Node 24. Mỗi lệnh chạy từ gốc repo, mỗi tiến trình dài một terminal. So với DN-01, company-service cần thêm **profile-service** (danh mục kỹ năng) đang chạy.

```bash
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000 (SSO của staff1, candidate1)
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,api-gateway -am install -DskipTests
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8081, seed tài khoản mẫu
mvn -f server/services/profile-service/pom.xml spring-boot:run                                     # :8082, danh mục 45 kỹ năng (Flyway)
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"    # :8085, seed Công ty A/B/C + 16 JD mẫu
mvn -f server/api-gateway/pom.xml spring-boot:run                                                  # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                    # http://localhost:3000
```

Biến cấu hình mới của company-service: `PROFILE_SERVICE_URL` (`app.profile.base-url`, mặc định `http://localhost:8082`). `INTERNAL_SERVICE_KEY` dùng chung cho cả hai chiều (company → identity và recruitment → company). Lưu ý chạy Maven trên PowerShell (đặt `-D...` trong nháy, không dùng `-am spring-boot:run`) xem [DN-01](DN-01-company-hr.md#5-cách-chạy).

Muốn thử ứng tuyển (UT-01) vào JD thật, chạy thêm recruitment-service. profile-service chưa có CV (HS-04) nên tạm lấy PDF CV từ mock:

```powershell
# Terminal mock: JWT_SECRET phải giống identity; MOCK_CV_OWNER_ID là id của candidate1 (GET /api/v1/auth/me)
$env:JWT_SECRET = 'your_super_secret_jwt_key_at_least_256_bits_long_rikkei_jobs'
$env:MOCK_CV_OWNER_ID = '<id của candidate1>'
cd mock; npm.cmd start
# Terminal recruitment: ngữ cảnh JD lấy từ company-service thật, PDF CV từ mock
# Java không đọc .env. INTERNAL_SERVICE_KEY phải bằng khoá company-service nhận (mặc định 'dev-internal-key');
# để trống thì mọi lần ứng tuyển lỗi 503 DEPENDENCY_NOT_CONFIGURED.
# Nếu identity dùng JWT_SECRET khác mặc định thì đặt $env:JWT_SECRET giống hệt ở terminal này.
mvn -f server/pom.xml -pl services/recruitment-service -am install -DskipTests
$env:INTERNAL_SERVICE_KEY = 'dev-internal-key'
$env:COMPANY_SERVICE_URL = 'http://localhost:8085'
$env:PROFILE_SERVICE_URL = 'http://localhost:9000'
java -jar server/services/recruitment-service/target/recruitment-service-1.0.0-SNAPSHOT.jar   # :8083
```

Đặt lại JD mẫu trên DB dev (chỉ xoá dữ liệu JD, không đụng bảng khác), rồi khởi động lại company-service với profile `dev`. Từ DN-06/DN-07 có thêm `match_scores` và `company_actions` trỏ tới JD nên phải xoá trước:

```sql
DELETE FROM company.match_scores;
DELETE FROM company.company_actions;
DELETE FROM company.job_skills;
DELETE FROM company.jobs;
```

Test backend không cần Postgres: `mvn -f server/pom.xml -B clean test` (company-service dùng H2 `MODE=PostgreSQL` + Flyway; profile-service và identity được giả lập bằng `MockRestServiceServer`/mock bean). Test của recruitment-service cần Testcontainers (Docker) hoặc một DB kiểm thử riêng qua `UT01_TEST_DB_URL`, xem [UT-02](UT-02-application-pipeline.md).

Đi các kịch bản bằng [DN-02.http](DN-02.http) và giao diện `/hr/jobs`.

## 7. Dữ liệu mẫu

Chỉ có khi chạy company-service với profile `dev` (`DEV_DATA_ENABLED=true`), chạy lại không tạo trùng. 5 JD của **Công ty A**, `created_by` = hr1, id `00000000-0000-0000-0003-00000000000{1..5}`. Các JD đều Hybrid, 2 người, lương 10–20 triệu, ở Hà Nội với địa chỉ "Số 1 Duy Tân, Cầu Giấy, Hà Nội", riêng JD4 gắn chi nhánh Hồ Chí Minh nên ở Hồ Chí Minh với địa chỉ "Số 25 Nguyễn Huệ, Quận 1, Hồ Chí Minh"; hạn nộp tính theo `Clock` (hôm nay + 45 ngày) để seed không hết hạn. Seeder không gọi profile-service, dùng thẳng UUID kỹ năng cố định của `V2__skill_catalog.sql` (`JAVA` = `00000000-0000-0000-0001-000000000001`...). JD10–JD16 và công ty C (bị khoá) do DN-04 thêm, xem [DN-04 mục 6](DN-04-job-board.md#6-dữ-liệu-mẫu).

| id (đuôi) | Tiêu đề | Cấp độ | Loại | Trạng thái | Chi nhánh | Kỹ năng / ghi chú |
| --- | --- | --- | --- | --- | --- | --- |
| `…0001` | Junior Backend Developer (Java/Spring Boot) | JUNIOR | FULLTIME | `REJECTED` | Trụ sở Hà Nội | lý do "Mức lương chưa rõ đơn vị, phần quyền lợi còn sơ sài."; bắt buộc `JAVA` 70, `OOP` 70, `SPRING_BOOT` 40, `SQL` 40, `REST_API` 40, `GIT` 70; ưu tiên `DOCKER` 40, `COMMUNICATION` 40, `AGILE` 20 |
| `…0002` | Fresher ReactJS | FRESHER | FULLTIME | `PENDING` | Trụ sở Hà Nội | bắt buộc `REACTJS`, `JAVASCRIPT`, `HTML_CSS` 40 |
| `…0003` | Thực tập sinh Tester | INTERN | INTERNSHIP | `APPROVED` | Trụ sở Hà Nội | bắt buộc `TESTING` 40; dùng để ứng tuyển thử (UT-01) |
| `…0004` | Middle Java Developer | MIDDLE | FULLTIME | `DRAFT` | Chi nhánh Hồ Chí Minh (tạm đóng) | JD nháp gắn chi nhánh đã ngừng hoạt động (`INACTIVE`); chưa có hạn nộp, chưa có kỹ năng |
| `…0005` | Senior DevOps | SENIOR | FULLTIME | `CLOSED` | không có chi nhánh | hạn nộp đã qua (hôm nay − 10 ngày) |

**Tỉnh của JD mẫu (UI-02):** seeder gắn `job_provinces` theo `city` của JD (Hà Nội → `HA_NOI`, Đà Nẵng → `DA_NANG`, Hồ Chí Minh → `HO_CHI_MINH`), mỗi JD một tỉnh, nên JD4 → `HO_CHI_MINH`, JD13 và JD16 → `DA_NANG`, JD14 và JD15 → `HO_CHI_MINH`, các JD còn lại → `HA_NOI`. Thêm **JD17** "Kỹ sư phần mềm làm việc tại Hà Nội hoặc Đà Nẵng (mẫu UI-02)" (Công ty A, `APPROVED`, không gắn chi nhánh) tuyển ở hai tỉnh `HA_NOI` + `DA_NANG`, `city` = "Hà Nội, Đà Nẵng". Các JD đang gắn `branchId` giữ nguyên chi nhánh (dữ liệu cũ chỉ đọc, để luồng offer còn dữ liệu).

Chi nhánh của các JD khác (Công ty A): JD6, JD7 và JD12 → Trụ sở Hà Nội; JD13 → Chi nhánh Đà Nẵng; JD10 không có chi nhánh. JD gắn chi nhánh mang đúng thành phố và địa chỉ của chi nhánh (snapshot không lệch). Danh sách ba chi nhánh (id, tên, thành phố, địa chỉ, trạng thái) ở [DN-01 mục 6](DN-01-company-hr.md#6-dữ-liệu-mẫu).

**DB dev cũ:** seeder không sửa JD hay chi nhánh đã có. Muốn JD mẫu mang chi nhánh và tỉnh thì xoá `company.job_provinces`, `company.job_skills`, `company.jobs` (và `company.company_branch` nếu cần seed lại ba chi nhánh), rồi khởi động lại company-service profile `dev`.

Tài khoản (seed của identity/company DN-01): `hr1@rikkeijobs.test` (Công ty A) và `hr2@rikkeijobs.test` (Công ty B), mật khẩu `Test@123`; `candidate1` đăng nhập SSO với `lmsUserId` `lms-sv-001`. `GET /staff/companies` cho Công ty A trả `jdCount = 9` (10 JD seed của Công ty A trừ 1 JD nháp; JD10, JD12, JD13 do DN-04 thêm).

Từ DN-07 có thêm 2 JD của **Công ty B** (`…0008` "Thực tập sinh Marketing" `APPROVED`, `…0009` "Nhân viên vận hành sàn TMĐT" `PENDING`) và 2 JD `APPROVED` của DN-06 (`…0006`, `…0007`). JD HR gửi duyệt được cán bộ duyệt / trả lại ở `/staff/jobs` (DN-07, [DN-07-job-review.md](DN-07-job-review.md)); không còn cần cập nhật SQL tạm.

## 8. Ca kiểm thử

| # | Ca | Cách thử | Kết quả mong đợi | Test tự động |
| --- | --- | --- | --- | --- |
| 1 | Tạo nháp, `INTERNSHIP` (tiêu chí 5) | `DN-02.http` 3a, 3b | 201 `DRAFT`, `companyId` = A dù body gửi khác; `type = INTERNSHIP` đọc lại đúng | `JobApiTest` (`createWithTitleOnlyIsDraftOfOwnCompany`, `createAndUpdateInternshipType`), `JobPersistenceTest` |
| 2 | Hạn nộp quá khứ, lương min > max (tiêu chí 2) | 3c, 3d; giao diện | 400 `errors.deadline`, `errors.salaryMax`; hạn nộp đúng hôm nay giờ VN được | `JobApiTest`, `JobRulesTest.todayUsesVietnamTime` |
| 3 | Kỹ năng sai | 3e, 3f | ngoài danh mục → 400 `errors.skills`; trùng, `minScore` 0/101, > 20 kỹ năng → 400; profile tắt → 503, JD không đổi | `JobApiTest` (`unknownSkillRejectedAndNothingWritten`, `invalidSkillPayloadRejected`), `HttpSkillCatalogClientTest` |
| 4 | Gửi duyệt thiếu kỹ năng bắt buộc (tiêu chí 1) | 4a, 4d; bước 2 của form | 400, `errors` liệt kê mọi trường thiếu, `errors.skills`; form chuyển về bước 2 | `JobLifecycleApiTest.submitListsAllMissingFields`, `JobRulesTest.submitNeedsRequiredSkill` |
| 5 | Ma trận trạng thái | 4f–4h, 5c, 8d, 8f | sửa `PENDING`/`CLOSED` → 409 `JOB_NOT_EDITABLE`; gửi lần hai → 409 `INVALID_JOB_STATUS`; `REJECTED` → `PENDING`, `rejectReason` null; đóng chỉ từ `APPROVED` | `JobLifecycleApiTest`, `JobApiTest.editApprovedGoesBackToPending` |
| 6 | Sửa JD đã duyệt → `PENDING` (tiêu chí 4) | 8d; giao diện "Lưu và gửi duyệt lại" | 200 `PENDING`; bỏ hết kỹ năng bắt buộc → 400, JD vẫn `APPROVED` | `JobApiTest.editApprovedGoesBackToPending` |
| 7 | Công ty khác (tiêu chí 3) | 6a, 6b, 2d | 404 giống id không tồn tại; hr2 không thấy JD của A; thay kỹ năng JD của A → 404, danh mục không bị gọi | `JobApiTest.otherCompanyCannotReplaceSkills`, `JobLifecycleApiTest.otherCompanyAndLocked` |
| 8 | Vai trò, HR bị khoá, công ty LOCKED | 6d | STAFF/CANDIDATE → 403; HR bị khoá → 401 `ACCOUNT_DISABLED`; công ty LOCKED (từ DN-07): mọi request của HR → 401 `ACCOUNT_DISABLED` | `JobApiTest.rolesAndLockedCompany`, `JobLifecycleApiTest.otherCompanyAndLocked` |
| 9 | Danh sách | 2a–2c | lọc đúng, `total` đúng, `status` sai → 400 | `JobApiTest.listMineFiltersAndPages` |
| 10 | `application-context` | 7a–7e, 8e | body đúng hợp đồng (deadline 00:00 ngày kế tiếp +07:00, `hrEmails` bỏ HR bị khoá); thiếu/sai khoá → 401; id lạ → 404; qua gateway → 404 | `InternalJobContextApiTest` |
| 11 | `jdCount` | `DN-05.http` 2a | đếm mọi trạng thái trừ `DRAFT` | `StaffCompanyListApiTest.jdCountCountsNonDraftJobs`, `JobPersistenceTest.countExcludingDraft` |
| 12 | Seeder | khởi động profile `dev` hai lần | đủ 5 JD/5 trạng thái, không trùng | `DevDataSeederTest` |
| 13 | Gateway | mọi request `{{gw}}/jobs/...` | `/api/v1/jobs/**` tới company-service | `CompanyRouteIntegrationTest` |
| 14 | Lưu JD nhiều tỉnh/thành (UI-02) | `DN-02.http` 9a–9d | `POST`/`PUT` với `provinceCodes` lưu `job_provinces`, trả `provinces` theo thứ tự danh mục và `city` ghép bằng `", "`; mã tỉnh lạ → 400 `errors.provinceCodes` `"Tỉnh/thành không hợp lệ"`; lưu nháp để trống tỉnh được | `JobApiTest`, `DevDataSeederTest` |
| 15 | Gửi duyệt & sửa JD `APPROVED` cần tỉnh/thành | `DN-02.http` 9e–9g | gửi duyệt hoặc sửa JD `APPROVED` (gồm `PUT /jobs/{id}/skills`) thiếu tỉnh → 400 `errors.provinceCodes` `"Vui lòng chọn ít nhất một tỉnh/thành"` (JD `APPROVED` giữ nguyên); `GET /public/jobs?provinceCode=HA_NOI` lọc theo mã tỉnh | `JobApiTest`, `PublicJobApiTest` |
| 16 | Ô chọn tỉnh/thành trong form JD | giao diện `/hr/jobs/new`, `/hr/jobs/{id}`; mục 5 | chọn nhiều tỉnh; chưa chọn tỉnh khi gửi duyệt bị chặn (task giao diện UI-02 làm riêng; dòng này chỉ ghi hợp đồng) | không có |

Tên lớp test là các lớp trong `server/services/company-service/src/test` và `server/api-gateway/src/test`.

## 9. Kết quả xác minh

Đã chạy trên nhánh `feature/DN-02-jobs`, ngày 18/11/2026:

- `mvn -f server/pom.xml -B clean test`: lần chạy thường dừng ở recruitment-service (46 lỗi, cả 46 do Testcontainers không tìm được Docker: Docker Desktop trả 400 cho client Testcontainers 1.19.8); 10 module trước đó SUCCESS, ai-service bị bỏ qua. Chạy lại với `UT01_TEST_DB_URL` trỏ tới một database kiểm thử riêng, trống (`rikkei_jobs_ut01_test`, không phải DB dev): **BUILD SUCCESS, 12 module, 700 test, 0 lỗi, 1 test có sẵn bị skip** (company-service 165 test, recruitment-service 77 test). Sau lượt sửa cuối (thêm `JobOptimisticLockApiTest`, company-service còn 166 test), chạy lại `clean test` toàn backend trừ recruitment-service (không sửa gì ở module này): BUILD SUCCESS.
- `web/`: `npm run type-check` và `npm run build` thành công (có route `/hr/jobs`, `/hr/jobs/new`, `/hr/jobs/[id]`); `npm run lint`: 0 lỗi, 1 cảnh báo có sẵn ở `commitlint.config.mjs`.
- `company-openapi.yaml`: `postman spec lint docs/api/company-openapi.yaml --issueType=syntax` báo "No issues found"; parse bằng `js-yaml` (trong `web/node_modules`) được 15 path.
- Chạy toàn luồng theo mục 6 (Postgres và MailHog trong Docker; mock; identity, company-service profile `dev`; profile-service; recruitment-service với PDF CV từ mock; gateway; web dev). Trước khi chạy đã xoá các dòng của `company.job_skills`, `company.jobs` rồi khởi động company-service để seed lại 5 JD:
  - hr1 đăng nhập → `/hr/jobs` hiện đủ 5 JD, mỗi JD một nhãn trạng thái, "5 JD · Trang 1/1".
  - Mở "Junior Backend Developer (Java/Spring Boot)": banner "Lý do trả lại: Mức lương chưa rõ đơn vị, phần quyền lợi còn sơ sài."; sửa lương từ 10 thành 12 triệu; bước 2 hiện 6 bắt buộc / 3 ưu tiên đúng seed; kéo SQL lên 55 ("55 · Khá"), chuyển Docker sang Bắt buộc, tìm "Lin" và thêm Linux → Gửi duyệt → về danh sách, báo "Đã gửi duyệt", JD thành "Chờ duyệt". `GET /jobs/{id}`: `PENDING`, `rejectReason` null, `salaryMin` 12000000, 10 kỹ năng đúng như đã chỉnh.
  - Mở lại JD đó: "Xem JD", "JD đang chờ duyệt, không sửa được.", mọi ô bị khoá; bước 2 không có ô thêm kỹ năng, 10 thanh trượt bị khoá, không có nút lưu/gửi.
  - "+ Tạo JD" → điền bước 1 → Lưu nháp: URL chuyển sang `/hr/jobs/{id}` mới, "Đã lưu". Bước 2 thêm SQL, Docker rồi chuyển cả hai sang Ưu tiên → Gửi duyệt: ở lại bước 2, nút bước 2 có dấu lỗi, thông báo "Cần ít nhất một kỹ năng bắt buộc" (zod chặn trước khi gọi API). Lưu nháp rồi gọi thẳng `POST /jobs/{id}/submit` → 400 `VALIDATION_ERROR`, `errors.skills` = "Cần ít nhất một kỹ năng bắt buộc".
  - `application-context` của "Thực tập sinh Tester" bằng `X-Internal-Key` → 200 `status` `APPROVED`, `deadline` `2027-01-03T00:00:00+07:00` (hạn nộp 02/01/2027), `companyLocked` false, `hrEmails` [hr1, hr-new]; thiếu khoá → 401 `INVALID_SERVICE_KEY`; gọi qua gateway → 404.
  - candidate1 (SSO `lms-sv-001`) `POST /api/v1/recruitment/jobs/{…0003}/apply` với CV mẫu của mock → 201 `SUBMITTED`; MailHog nhận 2 email "Có đơn ứng tuyển mới: Thực tập sinh Tester" gửi hr1 và hr-new.
  - **Sau đó** mở JD "Đang tuyển" đó, sửa Số lượng 2 → 3, "Lưu và gửi duyệt lại" → hộp xác nhận đúng nội dung → xác nhận → về danh sách, báo "Đã lưu và gửi duyệt lại", JD thành "Chờ duyệt". `application-context` giờ trả `PENDING`; một ứng viên khác ứng tuyển JD này → 409 "Vị trí hiện không nhận hồ sơ ứng tuyển."; đơn của candidate1 vẫn `SUBMITTED`.
  - Request trong `DN-02.http` (mục 2, 3, 4, 6, 7, 8f) cho đúng kết quả ghi trong file: 3a `companyId` vẫn là A và `DRAFT` dù body gửi B/`APPROVED`; 3b `INTERNSHIP` lưu được, kỹ năng bắt buộc đứng trước; 3c/3d/3e/3f 400 đúng khoá `errors`; 4a liệt kê mọi trường thiếu; 4d 400 `errors.skills`; 4f `PENDING`, 4g 409 `INVALID_JOB_STATUS`; sửa JD `PENDING`/`CLOSED` → 409 `JOB_NOT_EDITABLE`; đóng JD `DRAFT`/`PENDING` → 409; hr2 xem, sửa, thay kỹ năng JD của A → 404 giống id không tồn tại; token CANDIDATE `POST /jobs` và token STAFF `GET /jobs/{id}` → 403; JWT thay cho khoá nội bộ → 401; JD nháp chưa có hạn nộp → `deadline` = `createdAt`. `GET /staff/companies` (staff1): Công ty A `jdCount` 5 (1 `CLOSED` + 4 `PENDING`, bỏ 4 `DRAFT`).
  - Tắt profile-service rồi `PUT /jobs/{id}/skills` → 503 `EXTERNAL_UNAVAILABLE` "Không kiểm tra được danh mục kỹ năng, vui lòng thử lại.", kỹ năng và `updatedAt` của JD không đổi; `PUT /jobs/{id}` không kèm `skills` vẫn 200.
- Sau lượt sửa form (đặt lại cả danh sách kỹ năng sau khi lưu): thêm kỹ năng bắt buộc vào JD có sẵn rồi "Gửi duyệt" → console không còn cảnh báo trùng `key`, kỹ năng lưu đúng; JD bị gửi duyệt từ nơi khác trong lúc form còn thay đổi chưa lưu → "Lưu nháp" báo "JD vừa được cập nhật ở nơi khác, đã tải lại", danh sách kỹ năng khớp server.
- Người làm task kiểm tra lại trên giao diện với dữ liệu seed (hr1, hr2, candidate1, staff1), đạt: danh sách và lọc theo trạng thái; sửa JD bị trả lại (banner lý do, thanh trượt đổi bậc đúng mốc 40/70/85, chuyển khối, thêm kỹ năng) rồi gửi duyệt; JD chờ duyệt chỉ xem; tạo JD mới loại Thực tập với lỗi hạn nộp quá khứ, lương min > max, số lượng quá lớn; gửi duyệt thiếu kỹ năng bắt buộc bị chặn ở bước 2, bấm gửi hai lần chỉ gửi một lần; candidate1 ứng tuyển JD đang tuyển qua `/candidate/applications/new?jobId=…`, MailHog nhận email cho HR, nộp lại → 409; sửa JD đang tuyển → hộp xác nhận → Chờ duyệt, ứng tuyển lại bị chặn; hr2 mở JD của Công ty A → "Không tìm thấy JD"; cột Số JD ở `/staff/companies` đúng.
- Chưa thử tay: đóng JD `APPROVED`, công ty `LOCKED` và HR bị khoá; các ca này có test tự động ở mục 8.

**Ảnh minh chứng** (giao diện sau khi làm lại — DN-05 UI refresh, trong khung HR của hr1; chụp ngày 2026-11-25; Công ty A trên DB dev tên "RikkeiSoft"):

| Ca (mục 8) | Ảnh | Nội dung |
| --- | --- | --- |
| 9 | ![Danh sách tin tuyển dụng](screenshots/DN-02/list-job.png) | `/hr/jobs` "Tin tuyển dụng": 6 thẻ số liệu (Tất cả 11, Nháp 2, Chờ duyệt 6, Đang tuyển 2, Bị trả lại 0, Đã đóng 1), dòng phụ dưới tiêu đề ("N kỹ năng bắt buộc" / "Chưa có kỹ năng bắt buộc"), hạn nộp kèm "còn N ngày" / "đã quá hạn". Lúc chụp không có JD đang tuyển nào hết hạn trong 7 ngày và không có JD bị trả lại, nên chưa thấy dòng "N sắp hết hạn" và dòng lý do trả lại (hai trường hợp này có test tự động) |
| 5 | ![Menu thao tác](screenshots/DN-02/job-row-menu.png) | Menu ⋯ mở trên tin nháp "Middle Java Developer": "Sửa", "Gửi duyệt" |
| 5 | ![Đóng tin từ menu](screenshots/DN-02/job-close-confirm.png) | Menu ⋯ → "Đóng JD" trên tin đang tuyển JD6: hộp "Đóng JD?" với nút "Đóng JD" màu đỏ (bấm Huỷ sau khi chụp, JD6 vẫn đang tuyển) |
| 2 | ![Lỗi bước 1](screenshots/DN-02/step1-errors.png) | Tạo tin: lương tối đa nhỏ hơn tối thiểu và hạn nộp ở quá khứ báo lỗi dưới từng ô, bước 1 có dấu "!"; thẻ "Xem trước như ứng viên" bên phải; thanh nút dính đáy |
| 4 | ![Gửi duyệt thiếu kỹ năng bắt buộc](screenshots/DN-02/submit-no-required-skill.png) | Chỉ có kỹ năng ưu tiên (Git, Docker), bấm Gửi duyệt: "Cần ít nhất một kỹ năng bắt buộc", ở lại bước 2, không gửi request nào |
| — | ![Bước kỹ năng và xem trước](screenshots/DN-02/skills-step.png) | Bước 2: khối Bắt buộc (Java 70 · Tốt, Spring Boot 85 · Xuất sắc) / Ưu tiên (Git, Docker 40 · Khá), thanh trượt có mốc 40/70/85; thẻ xem trước hiện chip kỹ năng (bắt buộc đỏ, ưu tiên xám) |
| 5 | ![Tin chờ duyệt chỉ xem](screenshots/DN-02/pending-readonly.png) | Tin "Chờ duyệt": "JD đang chờ duyệt, không sửa được.", mọi ô bị khoá, không có thanh nút |

Hộp xác nhận "Lưu và gửi duyệt lại" (ca 6) không chụp lại; đã kiểm ở lần chạy ngày 18/11/2026 phía trên và có test tự động ở mục 8.

### Chi nhánh công ty (M5)

Chạy qua gateway 8080 ngày 2026-12-08 (Postgres/Redis/RabbitMQ/MailHog Docker Compose; mock; identity và company-service profile `dev`; gateway). DB dev là volume cũ: đã xoá 16 JD seed (id tiền tố `0003`) cùng `job_skills` của chúng rồi khởi động lại company-service để seed lại 16 JD mang chi nhánh; 52 JD runtime khác (của NT-16) giữ nguyên, đều `branch_id = NULL`. Đạt:

- **Seeder (Postgres thật):** `company.company_branch` có đúng 3 chi nhánh của Công ty A — Trụ sở Hà Nội (Hà Nội, `ACTIVE`), Chi nhánh Đà Nẵng (Đà Nẵng, `ACTIVE`), Chi nhánh Hồ Chí Minh (tạm đóng) (Hồ Chí Minh, `INACTIVE`). JD1/2/3/6/7/12 → Hà Nội, JD13 → Đà Nẵng, JD4 (`DRAFT`) → Hồ Chí Minh (chi nhánh `INACTIVE`), JD5 và JD10 `branch_id` null; `city`/`address` mỗi JD gắn chi nhánh bằng đúng của chi nhánh.
- **Bước 1 (danh sách):** hr1 `GET /api/v1/companies/me/branches` → 3 chi nhánh, hai `ACTIVE` đứng trước (Chi nhánh Đà Nẵng, Trụ sở Hà Nội), `INACTIVE` cuối. hr2 (Công ty B) gọi cùng đường dẫn → mảng rỗng `[]`.
- **STAFF:** staff1 (SSO bằng vé dev `lms-st-001`) `GET /api/v1/staff/jobs/{JD13}` → `job.branchName` = "Chi nhánh Đà Nẵng", `job.city` = "Đà Nẵng".
- **Gửi duyệt thiếu chi nhánh (Review Focus 5 / Bước 4):** hr1 (Công ty A có chi nhánh `ACTIVE`) tạo JD nháp, bổ sung thông tin chung nhưng không gắn chi nhánh → `POST /api/v1/jobs/{id}/submit` → `400 VALIDATION_ERROR`, `errors.branchId` = "Vui lòng chọn chi nhánh".
- **Snapshot không lan (Review Focus 5):** đổi `city` của chi nhánh Đà Nẵng qua `PUT /api/v1/companies/me/branches/{id}` → `GET /api/v1/public/jobs/{JD13}` vẫn trả `city` "Đà Nẵng" và địa chỉ cũ; JD đã chụp địa điểm không đổi theo chi nhánh.
- **Luồng chính (Bước 2):** hr1 thêm chi nhánh "Chi nhánh Cần Thơ" (Cần Thơ) → tạo JD gắn chi nhánh đó, đủ trường và kỹ năng bắt buộc → gửi duyệt (`PENDING`, `branchName`/`city` theo chi nhánh) → staff1 `GET /api/v1/staff/jobs/{id}` thấy `job.branchName` = "Chi nhánh Cần Thơ", `job.city` = "Cần Thơ" → `POST .../approve` → `APPROVED` → `GET /api/v1/public/jobs/{id}` trả `city` "Cần Thơ".
- **Review Focus 5 (sửa + ngừng chi nhánh):** đổi tên và địa chỉ chi nhánh Cần Thơ rồi `PATCH .../status INACTIVE` → JD công khai ở trên vẫn giữ `city`/`address` đã chụp (không theo địa chỉ mới của chi nhánh). Một JD khác đang `PENDING` gắn chính chi nhánh đó, sau khi chi nhánh bị ngừng, staff1 `POST .../approve` vẫn `200 APPROVED` (duyệt không kiểm tra lại chi nhánh).
- **Đường cũ / Công ty B (Bước 4):** hr2 (Công ty B, không có chi nhánh) tạo JD không chọn chi nhánh, nhập tay `city`/`address`, bổ sung kỹ năng bắt buộc → gửi duyệt `200 PENDING` (công ty không có chi nhánh `ACTIVE` nên không bắt buộc). hr1 (Công ty A có chi nhánh `ACTIVE`) gửi duyệt JD không chọn chi nhánh → `400 errors.branchId` "Vui lòng chọn chi nhánh".
- **Mở khóa Công ty B:** DB dev cũ để Công ty B `LOCKED`; mở lại bằng `POST /api/v1/staff/companies/{B}/unlock` (staff1) trước khi chạy đường Công ty B. Luồng kỹ năng dùng profile-service (chạy kèm); khi tắt profile-service, `PUT /jobs/{id}/skills` trả `503`.

Lưu ý: lượt thử đã đổi tên/thành phố một số chi nhánh và tạo JD thử trên DB dev; seed lại trên DB sạch sẽ khôi phục.
