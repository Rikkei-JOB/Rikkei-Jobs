# DN-04 · Trang việc làm cho ứng viên: lọc, điểm khớp, lượt xem

| Mục | Giá trị |
| --- | --- |
| Mã task | DN-04 |
| Service | `company-service` (8085) qua `api-gateway` (8080); gọi nội bộ sang `profile-service` (8082) để tính điểm khớp |
| Frontend | `/jobs`, `/jobs/{jobId}` (khách); `/candidate/jobs`, `/candidate/jobs/{jobId}` (ứng viên) |
| Phụ thuộc | DN-02 (`jobs`, `job_skills`), DN-06 (`MatchCalculator`, `GET /jobs/{id}/match/me`, `MatchScoreCard`), DN-07 (khoá công ty `LOCKED`, đóng JD), UI-01 (nền `/public/jobs`, `JobBoard`), HS-01 (`skill_scores`, `GET /skills`) |
| OpenAPI | [company-openapi.yaml](company-openapi.yaml) (path `/public/jobs`, `/public/jobs/{id}`, `/jobs/{id}/match/me`) |
| Công thức | [docs/matching.md](../matching.md) (nguồn duy nhất của công thức điểm khớp DN-06) |
| Request mẫu | [DN-04.http](DN-04.http) |
| Thiết kế | `docs/superpowers/specs/2026-11-30-dn-04-job-board-design.md` (tệp cục bộ, không theo dõi trong git) |

## 1. Mục tiêu

Xây dựng trang việc làm cho ứng viên tìm kiếm, kết hợp nhiều bộ lọc và thấy ngay mức độ phù hợp với hồ sơ của mình:

- Khách chưa đăng nhập xem được danh sách và chi tiết các tin đang tuyển (`status = APPROVED`, chưa quá hạn nộp theo `Asia/Ho_Chi_Minh`, công ty `ACTIVE`) tại `/jobs` và `/jobs/{jobId}`.
- Ứng viên đã đăng nhập (`CANDIDATE`) dùng `/candidate/jobs` và `/candidate/jobs/{jobId}` (dùng chung component `JobBoard` và `JobDetailPage`), thấy thêm nhãn `% khớp` (0–100, theo kỹ năng đã xác minh) trên từng thẻ, sắp xếp được theo **Phù hợp nhất** (`sort=match`), và ở chi tiết tin thấy thẻ giải thích kỹ năng đạt/thiếu (`MatchScoreCard`, DN-06) cùng nút **Ứng tuyển** (`ApplyButton`, UT-01).
- Mỗi lần mở trang chi tiết tin tuyển dụng ghi nhận một dòng vào bảng `company.job_views` để phục vụ thống kê lượt xem cho doanh nghiệp (UT-05).

## 2. Ngoài phạm vi

- Không đọc và không ghi bảng đệm `match_scores` khi chấm điểm cho danh sách việc làm; không sửa công thức ở `docs/matching.md` hay `MatchService` / `MatchCalculator` của DN-06.
- Không tạo đường `GET /jobs` công khai: không gian `/jobs/**` thuộc về HR quản lý JD (DN-02), còn trang việc làm mở rộng `/public/jobs` và `/public/jobs/{id}` của UI-01.
- Không khử trùng lặp lượt xem trong `job_views` và chưa làm API/màn hình thống kê lượt xem (thuộc UT-05).
- Không phát triển màn hình nghiệp vụ của Staff hay Mentor ngoài thanh menu (milestone M7 cùng nhánh chỉ chuyển khung điều hướng của Staff/Mentor sang thanh ngang, không thêm tính năng nghiệp vụ và không đổi khung Admin).
- Không triển khai full-text search (tìm theo từ khoá, vị trí và thành phố tiếp tục dùng `LIKE` không phân biệt hoa thường).

## 3. Cơ sở dữ liệu

Migrations mới trong `company-service` (`server/services/company-service/src/main/resources/db/migration/`, mặc định schema `company`):

### 3.1 `V8__job_board_indexes.sql`

```sql
CREATE INDEX idx_jobs_city ON jobs (city);
CREATE INDEX idx_job_skills_skill_id ON job_skills (skill_id);
```

- `idx_job_skills_skill_id (skill_id)`: phục vụ trực tiếp subquery `skill.get("skillId").in(...)` trong `PublicJobSpecifications.anySkill(skillIds)` (bộ lọc kỹ năng) và `PublicJobSpecifications.keyword(pattern, qSkillIds)` (từ khoá khớp tên kỹ năng).
- `idx_jobs_city (city)`: tạo theo yêu cầu đề bài, nhưng **ghi chú trung thực theo code thực tế**: `PublicJobSpecifications.cityContains` đang lọc bằng `cb.like(cb.lower(root.get("city")), pattern, '\\')` với `pattern` dạng `%<chuỗi viết thường>%` (để `"Hồ Chí Minh"` khớp được `"TP. Hồ Chí Minh"`). Vì truy vấn bọc `lower(city)` và có ký tự đại diện đầu `%…%`, B-tree index `idx_jobs_city` không giúp tăng tốc truy vấn lọc thành phố hiện tại mà chỉ có tác dụng nếu so khớp bằng (`=`) hoặc khớp đầu phân biệt hoa thường.
- Các chỉ mục từ migration trước vẫn phục vụ điều kiện hiển thị: `jobs(status, deadline)` (V6) và `jobs(company_id, status, updated_at)` (V3).

### 3.2 `V9__job_views.sql`

Bảng `job_views` lưu từng lượt mở trang chi tiết tin tuyển dụng:

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | Sinh ở ứng dụng |
| `job_id` | `UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE` | Xoá JD thì xoá theo các lượt xem của JD đó |
| `user_id` | `UUID` (cho phép `NULL`) | `sub` của JWT hợp lệ (mọi vai trò); `NULL` nghĩa là khách chưa đăng nhập hoặc token không hợp lệ. **Không có khoá ngoại** sang `public.users` (không tạo FK chéo schema/service) |
| `viewed_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | Lấy từ bean `Clock` (viết `TIMESTAMP WITH TIME ZONE` thay vì bí danh `TIMESTAMPTZ` để tương thích H2 trong test) |

Chỉ mục đi kèm: `CREATE INDEX idx_job_views_job_viewed ON job_views (job_id, viewed_at);` phục vụ truy vấn thống kê theo JD và khoảng thời gian của UT-05.

## 4. API

Qua `api-gateway` tại `http://localhost:8080/api/v1` (gateway cắt tiền tố `/api/v1`, định tuyến `/api/v1/public/**` và `/api/v1/jobs/**` về `company-service` cổng 8085). Khi thành công trả thẳng DTO; khi lỗi trả `{code, message, errors?}` với `message` tiếng Việt.

### 4.1 `GET /public/jobs` — Danh sách và tìm kiếm việc làm

Mọi nhánh truy vấn (kể cả `sort=match`) đều đi qua cùng một điều kiện gốc `PublicJobSpecifications.visible(today)`: chỉ trả JD có `status = APPROVED`, `deadline >= hôm nay` theo múi giờ `Asia/Ho_Chi_Minh` (hoặc `deadline IS NULL`) và thuộc công ty có `status = ACTIVE`.

| Tham số | Kiểu / mặc định | Ngữ nghĩa |
| --- | --- | --- |
| `q` | `string`, tuỳ chọn | Khớp một phần không phân biệt hoa thường (thoát `\`, `%`, `_`) trên `title`, `position` hoặc tên công ty (`companies.name`), **hoặc** (`OR`) JD có kỹ năng nằm trong `qSkillIds`. Chuỗi rỗng/chỉ khoảng trắng bị bỏ qua |
| `qSkillIds` | `UUID[]`, tuỳ chọn | Danh sách UUID kỹ năng do frontend ánh xạ từ từ khoá `q` theo `GET /skills`; chỉ dùng để mở rộng nhánh `OR` của `keyword(...)`, không lọc riêng như `skillIds` |
| `position` | `string`, tuỳ chọn | Lọc `lower(position) LIKE '%…%'` (thoát ký tự `LIKE`), kết hợp `AND` với các bộ lọc khác; JD có `position = NULL` tự bị loại khi lọc |
| `skillIds` | `UUID[]`, tuỳ chọn | Bộ lọc kỹ năng: giữ JD có **ít nhất một** kỹ năng trong danh sách (`skill_id IN (...)`, tính cả kỹ năng bắt buộc `required = true` lẫn ưu tiên `required = false`), kết hợp `AND` với các bộ lọc khác |
| `city` | `string`, tuỳ chọn | Lọc `lower(city) LIKE '%…%'` (thoát ký tự `LIKE`) để `"Hồ Chí Minh"` khớp cả `"TP. Hồ Chí Minh"`; JD có `city = NULL` bị loại |
| `level` | `JobLevel`, tuỳ chọn | Khớp bằng: `INTERN`, `FRESHER`, `JUNIOR`, `MIDDLE`, `SENIOR` |
| `workMode` | `WorkMode`, tuỳ chọn | Khớp bằng: `ONSITE`, `REMOTE`, `HYBRID` |
| `type` | `JobType`, tuỳ chọn | Khớp bằng: `FULLTIME`, `PARTTIME`, `INTERNSHIP` |
| `salaryFrom` | `long` (VND), tuỳ chọn | Cận dưới khoảng lương giao nhau (`COALESCE(salary_max, salary_min) >= salaryFrom`); JD không ghi lương bị loại khi có lọc lương |
| `salaryTo` | `long` (VND), tuỳ chọn | Cận trên khoảng lương giao nhau (`COALESCE(salary_min, salary_max) <= salaryTo`); JD không ghi lương bị loại khi có lọc lương |
| `companyId` | `UUID`, tuỳ chọn | Chỉ lấy các tin đang tuyển của công ty có `id = companyId` (trang chi tiết công ty dùng) |
| `sort` | `string`, mặc định `newest` | `newest` (`createdAt DESC, id DESC`), `salary` (`COALESCE(salary_max, salary_min, 0) DESC, createdAt DESC, id DESC`), hoặc `match` (điểm khớp giảm dần, bằng điểm thì `createdAt DESC, id DESC`) |
| `page` | `int`, mặc định `1` | Trang bắt đầu từ `1` (`page < 1` → 400) |
| `size` | `int`, mặc định `20` | Kích thước trang từ `1` đến `100` (ngoài khoảng → 400) |

**Trường `matchScore` trên mỗi `PublicJobItem`:**

- Có giá trị số nguyên `0..100` khi người gọi có JWT hợp lệ với vai trò `CANDIDATE` và lệnh gọi nội bộ `GET /internal/profiles/{userId}/verified-skills` (kèm `X-Internal-Key` và chuyển tiếp `Authorization`) thành công. `JobListMatcher` gọi `profile-service` **đúng một lần** cho cả request, tải `job_skills` một lần rồi tính bằng `MatchCalculator` trong bộ nhớ (không gọi danh mục kỹ năng, không đọc/ghi `match_scores`). JD không khai báo kỹ năng nào nhận `matchScore = 0`; ứng viên chưa có điểm xác minh nhận `0` cho các JD có kỹ năng.
- Bằng `null` (vắng mặt trong JSON do cấu hình Jackson bỏ trường `null`) khi: khách chưa đăng nhập, token không hợp lệ, người gọi thuộc vai trò khác (`HR`, `STAFF`, `MENTOR`, `ADMIN`), hoặc đang sắp `newest`/`salary` mà `profile-service` lỗi (chỉ ghi log cảnh báo `WARN` và vẫn trả trang kết quả 200).

**Chi tiết khi `sort=match`:**

- Chỉ có hiệu lực với `CANDIDATE`; khách và các vai trò khác truyền `sort=match` được xử lý giống hệt `newest` (không gọi `profile-service`, không báo lỗi).
- Các tham số `page`, `size`, `sort` được kiểm tra hợp lệ trước khi gọi `profile-service`.
- Truy vấn tối đa `app.job-board.match-sort-limit` (biến môi trường `JOB_BOARD_MATCH_SORT_LIMIT`, mặc định `1000`) JD mới nhất thoả `Specification` (`visible` + mọi bộ lọc). Nếu không có JD nào thoả bộ lọc thì trả ngay `{items: [], total: 0, page, size}` mà không gọi `profile-service`.
- Tính điểm cho toàn bộ tập lấy ra, sắp theo `score DESC`, `createdAt DESC`, `id DESC`, cắt trang trong bộ nhớ rồi mới nạp kỹ năng và tóm tắt công ty cho các JD thuộc trang hiện tại.
- `total` trong `PageResponse` bị cắt theo số JD thực sự được xếp hạng (`<= JOB_BOARD_MATCH_SORT_LIMIT`) để nút "Xem thêm" ở frontend không tải sang trang rỗng ngoài trần.
- Nếu không lấy được điểm kỹ năng từ `profile-service` (tắt, quá hạn chờ 5 giây, lỗi 5xx/401, hoặc thiếu `INTERNAL_SERVICE_KEY`), API trả **503 `EXTERNAL_UNAVAILABLE`** với thông báo `"Không lấy được điểm kỹ năng của ứng viên, vui lòng thử lại."`.

### 4.2 `GET /public/jobs/{id}` — Chi tiết việc làm và ghi lượt xem

- Tham số đường dẫn `id` (`UUID`) và tham số truy vấn `track` (`boolean`, mặc định `true`).
- Chỉ trả 200 `PublicJobDetail` khi JD thoả `visible(today)`. Phản hồi không chứa các trường nội bộ (`status`, `rejectReason`, `reviewedBy`, `reviewedAt`, `createdBy`); mảng `skills` chỉ gồm `{skillId, required, minScore}` (sắp `required` trước, `minScore` giảm dần) để frontend ghép tên từ `GET /skills`.
- Quy tắc `track`:
  - `track=true` (mặc định): sau khi đọc được JD hợp lệ, `JobViewRecorder` ghi một dòng vào `job_views` trong transaction riêng (`PROPAGATION_REQUIRES_NEW`) với `user_id = viewer.getUserId()` (khách hoặc token không hợp lệ thì `NULL`). Mọi `RuntimeException` khi ghi lượt xem chỉ ghi log `WARN`, không bao giờ làm hỏng phản hồi 200.
  - `track=false`: trả 200 nhưng không ghi `job_views` (phục vụ xem nhanh, prefetch, tin tương tự).
  - `track` không phải kiểu boolean (ví dụ `?track=abc`) → **400 `BAD_REQUEST`**, không ghi lượt xem.
  - JD không tồn tại, đang ở `DRAFT`/`PENDING`/`REJECTED`/`CLOSED`, đã quá hạn hoặc thuộc công ty `LOCKED` → trả cùng một **404 `NOT_FOUND`** (`"Không tìm thấy tin tuyển dụng hoặc tin đã hết hạn."`) và không ghi lượt xem.
- `GET /public/jobs`, `GET /jobs/{id}` (của HR) và `GET /internal/jobs/{jobId}/application-context` (của UT-01) không ghi lượt xem.

### 4.3 Bảng mã lỗi

| HTTP | `code` | Khi xảy ra |
| --- | --- | --- |
| 400 | `BAD_REQUEST` | `page < 1`, `size` ngoài `1..100`, `sort` khác `newest`/`salary`/`match`, enum (`level`, `workMode`, `type`) sai giá trị, `id`/`companyId`/`skillIds`/`qSkillIds` không phải UUID, hoặc `track` không phải boolean |
| 401 | `UNAUTHORIZED` | Thiếu hoặc sai JWT khi gọi `GET /jobs/{id}/match/me` (trên `/public/jobs/**` thiếu/sai token vẫn trả 200 như khách) |
| 401 | `ACCOUNT_DISABLED` | Gửi kèm JWT hợp lệ của HR đang bị khoá riêng hoặc thuộc công ty `LOCKED` (`HrLockedFilter` chặn trên mọi đường dẫn của `company-service`, kể cả `/public/**`); hoặc tài khoản bị vô hiệu hoá khi gọi `/jobs/{id}/match/me` |
| 403 | `FORBIDDEN` | Gọi `GET /jobs/{id}/match/me` bằng vai trò khác `CANDIDATE` |
| 403 | `MUST_CHANGE_PASSWORD` | Gửi kèm JWT hợp lệ có cờ `mustChangePassword = true` (`JwtAuthenticationFilter` chặn trước controller, kể cả trên `/public/**`) |
| 404 | `NOT_FOUND` | `GET /public/jobs/{id}` khi JD không tồn tại hoặc không hiển thị với ứng viên; `GET /jobs/{id}/match/me` khi JD không tồn tại hoặc chưa `APPROVED` |
| 503 | `EXTERNAL_UNAVAILABLE` | Không lấy được điểm kỹ năng xác minh từ `profile-service` khi ứng viên gọi `GET /public/jobs?sort=match` hoặc `GET /jobs/{id}/match/me` |

## 5. Phân quyền

**Vì sao dùng `GET /public/jobs` thay cho `GET /jobs`:** Đề bài ghi `GET /jobs`, nhưng trong `company-service` không gian `/jobs/**` đã thuộc nghiệp vụ quản lý JD của HR ở DN-02 (`POST /jobs`, `GET /jobs/{id}`, `PUT /jobs/{id}`, … yêu cầu vai trò `HR`). Trang việc làm của khách và ứng viên dùng `/public/jobs` và `/public/jobs/{id}` đã mở `permitAll` trong `CompanySecurityConfig` từ UI-01.

Trên hai endpoint `/public/jobs/**`, header `Authorization` là **tuỳ chọn**: không gửi hoặc gửi token sai chữ ký / hết hạn thì `JwtAuthenticationFilter` không xác thực và coi người gọi như khách (`200 OK`). Nếu gửi token hợp lệ thì `principal` có mặt (riêng token có `mustChangePassword = true` bị chặn `403`, và token của HR bị khoá riêng / thuộc công ty `LOCKED` bị `HrLockedFilter` chặn `401 ACCOUNT_DISABLED`). Trang chi tiết gọi thêm `GET /jobs/{id}/match/me` của DN-06 để lấy giải thích kỹ năng đạt/thiếu.

| Endpoint | Khách / token sai | `CANDIDATE` | `HR` (đang hoạt động) | `STAFF` | `MENTOR` | `ADMIN` |
| --- | --- | --- | --- | --- | --- | --- |
| `GET /public/jobs` | 200 (`matchScore` vắng; `sort=match` → `newest`) | 200, có `matchScore` (0–100) và sắp được `sort=match` | 200 (`matchScore` vắng; `sort=match` → `newest`) | 200 (`matchScore` vắng; `sort=match` → `newest`) | 200 (`matchScore` vắng; `sort=match` → `newest`) | 200 (`matchScore` vắng; `sort=match` → `newest`) |
| `GET /public/jobs/{id}` | 200; `track=true` ghi `job_views` với `user_id = NULL` | 200; `track=true` ghi `job_views` với `user_id` ứng viên | 200; `track=true` ghi `job_views` với `user_id` HR | 200; `track=true` ghi `job_views` với `user_id` cán bộ | 200; `track=true` ghi `job_views` với `user_id` mentor | 200; `track=true` ghi `job_views` với `user_id` admin |
| `GET /jobs/{id}/match/me` (DN-06) | 401 `UNAUTHORIZED` | 200 `MatchResponse` (JD `APPROVED`; khác → 404) | 403 `FORBIDDEN` | 403 `FORBIDDEN` | 403 `FORBIDDEN` | 403 `FORBIDDEN` |

## 6. Giao diện

- **Dùng chung `JobBoard` và `JobDetailPage`**: `/jobs` + `/jobs/[jobId]` (`basePath="/jobs"`, dành cho khách) và `/candidate/jobs` + `/candidate/jobs/[jobId]` (`basePath="/candidate/jobs"`, nằm trong `CandidateShell`) dùng chung bộ component trong `web/src/app/components/job-board/`. Trên `PublicHeader`, liên kết "Việc làm IT" trỏ về `/candidate/jobs` khi người dùng là ứng viên và `/jobs` khi chưa đăng nhập; biến `NEXT_PUBLIC_JOB_PAGE_PATH` mặc định là `/candidate/jobs`.
- **Tham số URL đồng bộ bộ lọc** (`router.replace(..., { scroll: false })`, F5 và Back/Forward giữ nguyên trạng thái):

  | Tham số URL | Ý nghĩa trên giao diện | Ánh xạ sang API `GET /public/jobs` |
  | --- | --- | --- |
  | `q` | Ô từ khoá (áp dụng khi bấm **Tìm kiếm** hoặc nhấn Enter) | `q` và `qSkillIds` (tự đổi từ khoá ≥ 2 ký tự không dấu sang ID kỹ năng khớp trong `GET /skills`) |
  | `position` | Ô nhập chữ **Vị trí** cạnh từ khoá trên thanh tìm kiếm | `position` |
  | `city` | Menu thành phố (`Hà Nội`, `Hồ Chí Minh`, `Đà Nẵng`) | `city` (mặc định tất cả thì xoá khỏi URL) |
  | `level` | Menu cấp bậc | `level` |
  | `mode` | Menu hình thức làm việc | `workMode` |
  | `type` | Menu loại hợp đồng | `type` |
  | `salary` | Menu mức lương (`lt15` dưới 15tr, `15to30` 15–30tr, `gt30` trên 30tr) | `salaryFrom` / `salaryTo` (tính bằng VND) |
  | `skills` | Popover **Kỹ năng** chọn nhiều theo nhóm (`SkillFilter`, dạng `<id1>,<id2>`, hiện `Kỹ năng (n)` và nút "Bỏ chọn tất cả") | `skillIds` (ID trùng hoặc không thuộc danh mục `GET /skills` tự bị bỏ qua khi đọc URL) |
  | `sort` | Menu sắp xếp (`salary` Lương cao nhất, `match` Phù hợp nhất; mặc định `newest` Mới nhất thì ẩn khỏi URL) | `sort` |
  | `job` | UUID tin đang chọn ở khung xem nhanh bên phải (màn hình `>= 1024px`) | Gọi chi tiết xem nhanh `GET /public/jobs/{id}?track=false` |

- **Sắp xếp "Phù hợp nhất" và dự phòng lỗi 503**: Tuỳ chọn `Phù hợp nhất` chỉ hiển thị khi `user.role === "CANDIDATE"` (khách mở thẳng URL `?sort=match` sẽ đọc thành `newest`). Khi `sort=match` gặp lỗi 503, vùng cảnh báo hiện nút **Thử lại** cùng nút **Sắp theo Mới nhất** để ứng viên quay về danh sách mặc định ngay.
- **Nhãn `% khớp` trên thẻ (`MatchBadge`, `job-parts.tsx`)**: Hiển thị `{score}% khớp` khi `matchScore != null`, luôn kèm chữ số và đổi màu theo ngưỡng DN-06: đỏ khi `< 50` (`jb-match-low`), vàng khi `50–79` (`jb-match-mid`), xanh khi `>= 80` (`jb-match-high`).
- **Gắn bearer cho `/public/**` và khoá cache theo người dùng**: `web/src/services/api.ts` tự đính `Authorization: Bearer <token>` cho cả `/public/**` khi có phiên đăng nhập (nhưng đưa `/public/` vào `SELF_HANDLED_401_PATHS` để 401 ở API công khai không đá về `/login`). `useBoardSearch` chờ store xác thực nạp xong (`hasHydrated`) và gắn `viewerId` (`user?.id ?? null`) vào `queryKey`, tránh dùng nhầm cache cũ sau khi đăng nhập/đăng xuất.
- **Trạng thái rỗng có chip gỡ từng bộ lọc (`FilterChips`, `filter-chips.tsx`)**: Khi không có tin khớp mà đang bật bộ lọc, trang hiện thông báo `"Không tìm thấy việc làm phù hợp"`, liệt kê từng bộ lọc đang bật thành chip có nút `×` gỡ riêng (kể cả từng kỹ năng đã chọn) kèm nút **Xoá bộ lọc**.
- **Khung xem nhanh, trang chi tiết và thẻ điểm khớp (`JobMatchPanel`, `job-match-panel.tsx`)**:
  - Ở màn hình rộng (`>= 1024px`), bấm thẻ trên danh sách đổi tin trong khung xem nhanh bên phải (có sẵn nút **Ứng tuyển** ngay trong khung); ở màn hình hẹp (`< 1024px`), bấm thẻ chuyển sang trang chi tiết và có thanh dính cuối màn hình (`jb-mobile-apply`) chứa nút **Ứng tuyển** + **Lưu việc làm**.
  - Với `CANDIDATE`: `JobMatchPanel` gọi `GET /jobs/{id}/match/me` qua `useMyJobMatch` (`staleTime: 60_000` tức 60 giây, `retry: false`) và hiển thị `MatchScoreCard` (kỹ năng đạt/thiếu, cảnh báo thiếu kỹ năng bắt buộc tối thiểu). Nhờ `retry: false`, khi `profile-service` trả 503 thẻ hiện ngay thông báo lỗi cùng nút **Thử lại** mà không làm hỏng nội dung JD hay nút **Ứng tuyển**.
  - Với khách chưa đăng nhập: hiện dòng `"Đăng nhập để xem mức phù hợp của hồ sơ với tin này."` dẫn tới `/login` (không gọi `match/me`). Các vai trò khác (`HR`, `STAFF`, `MENTOR`, `ADMIN`) không hiển thị khối này.
- **Quy tắc lượt xem ở frontend (`use-job-board.ts`, `job-board.service.ts`)**:
  - `jobBoardService.get` đặt mặc định `track = false`: khung xem nhanh (`useBoardJob`), tải trước khi rê chuột/focus (`usePrefetchBoardJob`), danh sách "Việc làm tương tự" và trang công ty không bao giờ gửi `track=true`.
  - Chỉ `useBoardJobView` trên `JobDetailPage` gửi `track=true` với query key riêng `["job-board", "job-view", id]`, chờ `hasHydrated` và danh mục kỹ năng sẵn sàng để gửi đúng một request có sẵn bearer token, đặt `gcTime: 0`, `staleTime: Infinity`, `refetchOnWindowFocus: false` (dùng cache từ xem nhanh/prefetch làm `placeholderData`). Mỗi lần mở trang chi tiết, F5 hoặc nhấn Back quay lại đều ghi đúng 1 lượt xem mới.
  - Lưu ý dev: khi chạy `npm run dev`, React `StrictMode` mount lại component một lần nên một lần mở trang chi tiết có thể ghi 2 dòng `job_views`; bản build production chỉ ghi 1 dòng.

### Ảnh màn hình minh chứng

| Màn hình | Ảnh |
| --- | --- |
| Danh sách việc làm của khách (không có `% khớp` và không có mục "Phù hợp nhất") | ![Danh sách khách](screenshots/DN-04/guest-list.png) |
| Danh sách việc làm của ứng viên có nhãn `% khớp` trên thẻ | ![Danh sách ứng viên](screenshots/DN-04/candidate-list-match.png) |
| Sắp xếp theo "Phù hợp nhất" (`sort=match`) | ![Sắp theo Phù hợp nhất](screenshots/DN-04/sort-best-match.png) |
| Kết hợp nhiều bộ lọc (vị trí, kỹ năng, thành phố) | ![Lọc kết hợp](screenshots/DN-04/combined-filters.png) |
| Trạng thái rỗng có chip gỡ từng bộ lọc | ![Trạng thái rỗng có chip](screenshots/DN-04/empty-chips.png) |
| Trang chi tiết JD của ứng viên kèm `MatchScoreCard` (kỹ năng đạt/thiếu) | ![Chi tiết JD và điểm khớp](screenshots/DN-04/detail-match-card.png) |

## 7. Cách chạy

Cần Docker (Postgres, MailHog), Java 21 + Maven 3.9+, Node 24. Chạy từ gốc repo, mỗi tiến trình dài một terminal (tương tự [DN-06 mục 5](DN-06-job-match.md#5-cách-chạy); thêm `recruitment-service` nếu muốn thử luôn luồng nộp đơn UT-01 trên trang chi tiết).

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000 (đăng nhập SSO)
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,api-gateway -am install -DskipTests
```

Đặt biến môi trường **trong mỗi terminal chạy Java** (trên PowerShell dùng `$env:INTERNAL_SERVICE_KEY="dev-internal-key"`, `$env:PROFILE_DEMO_DATA_ENABLED="true"`):

```bash
export INTERNAL_SERVICE_KEY=dev-internal-key          # giống nhau ở company-service và profile-service
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"        # :8081, seed tài khoản mẫu (chạy trước)
PROFILE_DEMO_DATA_ENABLED=true mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8082, danh mục + điểm kỹ năng mẫu
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"         # :8085, seed Công ty A/B/C và JD1–JD16
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/jobs và /candidate/jobs
```

Lưu ý khi chạy:

- **`INTERNAL_SERVICE_KEY=dev-internal-key` phải giống nhau ở cả `company-service` và `profile-service`.** `profile-service` mặc định khoá rỗng và từ chối mọi request nội bộ; nếu quên đặt biến này thì danh sách `newest` sẽ mất `matchScore`, còn `sort=match` và `GET /jobs/{id}/match/me` sẽ trả 503 `EXTERNAL_UNAVAILABLE`.
- `profile-service` cần chạy cả profile `dev` **và** `PROFILE_DEMO_DATA_ENABLED=true` để nạp điểm kỹ năng đã xác minh cho ứng viên mẫu; `identity-service` chạy profile `dev` trước để có tài khoản ứng viên và endpoint `/auth/dev/sso-ticket`.
- Trên PowerShell, luôn bọc tham số `-D` trong dấu nháy kép (`"-Dspring-boot.run.profiles=dev"`), **không** dùng `-am spring-boot:run` (sẽ lỗi ở parent POM), và dùng `npm.cmd` nếu `npm.ps1` bị chặn chính sách thực thi.
- Kiểm tra lượt xem đã ghi trong PostgreSQL:

  ```sql
  select job_id, user_id, viewed_at from company.job_views order by viewed_at desc limit 10;
  ```

- Lệnh kiểm thử: backend `mvn -f server/pom.xml clean test` (nếu `recruitment-service` gặp lỗi Testcontainers trên Docker Engine 29 thì trỏ `UT01_TEST_DB_URL` sang DB riêng `rikkei_jobs_test` như hướng dẫn ở [DN-06 mục 5](DN-06-job-match.md#5-cách-chạy), không trỏ vào `rikkei_jobs`); frontend trong `web/` chạy `npm run type-check`, `npm run lint`, `npm run build`.

## 8. Dữ liệu mẫu

Khi `company-service` chạy với profile `dev` (`app.dev-data.enabled=true`), `DevDataSeeder` giữ nguyên toàn bộ **Công ty A**, **Công ty B** và **JD1–JD9** của các task trước, đồng thời bổ sung dữ liệu mẫu cho DN-04 (tổng cộng 3 công ty và 16 JD; trong đó `/public/jobs` hiển thị **9 JD** gồm JD3, JD6, JD7, JD8 và JD12–JD16):

- **Công ty mới**: `COMPANY_C_ID = 00000000-0000-0000-0000-0000000000c3` — tên `Công ty C (đã khoá)`, mã số thuế `0105555555`, ngành `Dịch vụ CNTT`, quy mô `1-50` (trong code `DevDataSeeder` đặt `1-50` theo enum quy mô), thành phố `Hà Nội`, **`status = LOCKED`**, không có HR liên kết, không hiện ở `/public/companies` và `/public/jobs`.
- **7 JD mới (JD10–JD16, tất cả đều có `status = APPROVED`)**:

| Mã (`…0003-…`) | Công ty | Tiêu đề | Cấp / loại | Thành phố | Hình thức | Lương (VND) | Kỹ năng (B = bắt buộc, U = ưu tiên, `minScore`) | Hiện ở `/public/jobs` |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| JD10 (`…000000000010`) | Công ty A (`ACTIVE`) | `Backend Developer Java (đã hết hạn, mẫu DN-04)` | `JUNIOR` / `FULLTIME` | Hà Nội | `HYBRID` | 10–20 triệu | `deadline = today - 3`; B Java 60, B SQL 60 | **Không** (đã hết hạn) |
| JD11 (`…000000000011`) | Công ty C (`LOCKED`) | `Kỹ sư phần mềm Java (công ty bị khoá, mẫu DN-04)` | `MIDDLE` / `FULLTIME` | Hà Nội | `HYBRID` | 10–20 triệu | `deadline = today + 45`; B Java 60, B Spring Boot 50 | **Không** (công ty `LOCKED`) |
| JD12 (`…000000000012`) | Công ty A (`ACTIVE`) | `Java Spring Boot Developer (mẫu DN-04)` | `MIDDLE` / `FULLTIME` | Hà Nội | `HYBRID` | 22–35 triệu | B Java 70, B Spring Boot 60, B SQL 60, U Git 50, U Docker 40 | **Có** |
| JD13 (`…000000000013`) | Công ty A (`ACTIVE`) | `Fullstack Java và React (mẫu DN-04)` | `JUNIOR` / `FULLTIME` | Đà Nẵng | `REMOTE` | 15–25 triệu | B Java 60, B ReactJS 60, U JavaScript 50, U Git 50 | **Có** |
| JD14 (`…000000000014`) | Công ty B (`ACTIVE`) | `Lập trình viên Frontend ReactJS (mẫu DN-04)` | `JUNIOR` / `FULLTIME` | Hồ Chí Minh | `ONSITE` | 12–22 triệu | B ReactJS 70, B JavaScript 70, B HTML/CSS 60, U Git 50 | **Có** |
| JD15 (`…000000000015`) | Công ty B (`ACTIVE`) | `Kỹ sư DevOps Docker (mẫu DN-04)` | `SENIOR` / `FULLTIME` | Hồ Chí Minh | `REMOTE` | 35–50 triệu | B Docker 70, B Git 60, U Giao tiếp 50, U REST API 40 | **Có** |
| JD16 (`…000000000016`) | Công ty B (`ACTIVE`) | `Chuyên viên dữ liệu SQL (mẫu DN-04)` | `MIDDLE` / `FULLTIME` | Đà Nẵng | `HYBRID` | 18–28 triệu | B SQL 70, U Giao tiếp 50, U Git 40 | **Có** |

- **Tài khoản mẫu** (`identity-service` profile `dev`, mật khẩu chung `Test@123`):
  - Ứng viên: `candidate1` (SSO LMS `lms-sv-001`)
  - HR: `hr1@rikkeijobs.test` (Công ty A), `hr2@rikkeijobs.test` (Công ty B)
  - Cán bộ tuyển dụng: `staff1` (SSO LMS `lms-st-001`)
- **Điểm khớp của `candidate1` với các JD mẫu** (số lấy trực tiếp từ `GET /public/jobs` với token `candidate1`, chạy thật ngày 2026-12-01 trên DB `company` mới tinh; điểm kỹ năng đã xác minh nạp bởi `PROFILE_DEMO_DATA_ENABLED=true`):

  | JD | `matchScore` |
  | --- | --- |
  | JD7 (`…0007`, Fresher Java, mẫu DN-06) | 100 |
  | JD12 (`…0012`, Java Spring Boot Developer) | 85 |
  | JD16 (`…0016`, Chuyên viên dữ liệu SQL) | 85 |
  | JD14 (`…0014`, Frontend ReactJS) | 77 |
  | JD6 (`…0006`, Backend Developer Java, mẫu DN-06) | 77 |
  | JD13 (`…0013`, Fullstack Java và React) | 65 |
  | JD15 (`…0015`, Kỹ sư DevOps Docker) | 50 |
  | JD3, JD8 (`…0003`, `…0008`) | 0 |

  - Thứ tự `sort=match` thực tế: JD7 (100), JD16 (85), JD12 (85), JD14 (77), JD6 (77), JD13 (65), JD15 (50), JD8 (0), JD3 (0). Bằng điểm thì xếp `createdAt DESC, id DESC` nên JD16 đứng trước JD12 và JD14 trước JD6.
  - Thứ tự "Mới nhất" là JD16, JD15, JD14, JD13, JD12, JD8, JD7, JD6, JD3; hai thứ tự khác nhau rõ (đầu bảng `sort=match` là JD7 100%, còn "Mới nhất" là JD16 85%), nên không phải chỉnh `minScore` trong seeder.
  - Lưu ý: điểm thật của `candidate1` lệch so với phỏng đoán lúc thiết kế (JD14 ReactJS đạt 77, JD13 đạt 65) vì hồ sơ mẫu trong `profile-service` của `candidate1` có thêm JavaScript 70, HTML/CSS 70, Git 90, REST API 83,3 (và chưa có điểm xác minh cho ReactJS, Docker, Giao tiếp).

## 9. Trạng thái xác minh

**Ngày chạy: 2026-12-01.** Máy Windows 11, Docker 29.9.3 (Postgres, MailHog), JDK 21 (Corretto 21.0.13) + Maven qua `mvn`, Node 24, trình duyệt Edge (`UT01_BROWSER_CHANNEL=msedge`) cho Playwright. Chạy theo mục 7 với `identity-service` và `company-service` profile `dev`, `profile-service` profile `dev` kèm `PROFILE_DEMO_DATA_ENABLED=true`, `INTERNAL_SERVICE_KEY=dev-internal-key` ở cả hai service. `company-service` trỏ tới DB mới tinh `rikkei_jobs_dn04` (qua `COMPANY_DB_URL`) để seed đúng như mới cài; web chạy bản build production (`npm run build` rồi `npm start` cổng 3000) để mỗi lần mở chi tiết ghi đúng 1 dòng `job_views` (không bị `StrictMode` nhân đôi).

| Bước | Kết quả |
| --- | --- |
| Backend `mvn -f server/pom.xml clean test` | **BUILD SUCCESS**, mọi module đạt. `recruitment-service` chạy với DB riêng `rikkei_jobs_test` qua `UT01_TEST_DB_*` và `-Dspring.datasource.hikari.maximum-pool-size=2` (Testcontainers không dùng được trên Docker 29). Số test: common-core 14, api-gateway 31, identity 278, profile 196 (1 bỏ qua), company 377, internship 5, assessment 60, learning 5, recruitment 271, ai 5 |
| Frontend `npm run type-check` | Đạt, không lỗi |
| Frontend `npm run lint` | 0 lỗi, 1 cảnh báo có sẵn ở `commitlint.config.mjs` (`import/no-anonymous-default-export`) |
| Frontend `npm run build` | Đạt |
| Playwright (`dn04-job-board`, `dn04-job-detail`, `candidate-career`, `candidate-career.visual`, `candidate-topbar`, `ut01-apply`) | Chạy song song lần đầu 38 đạt, 5 lỗi quá thời gian do máy đang chạy song song `mvn test`; chạy lại `candidate-career` và `candidate-career.visual` với `--workers=1` thì **12/12 đạt**. Các spec `dn04-*`, `candidate-topbar`, `ut01-apply` đạt ở lần chạy đầu |
| Chạy thật | Đủ stack: Postgres, MailHog, mock :9000, identity :8081, profile :8082, company :8085, gateway :8080, web :3000. Chưa chạy `recruitment-service` (không cần cho DN-04) nên chuông thông báo của topbar gọi `/recruitment/me/notifications` nhận 500 từ gateway (lỗi console, không ảnh hưởng trang việc làm) |
| Seed trên API thật | `GET /public/jobs` (khách) trả `total = 9`: JD3, JD6, JD7, JD8, JD12–JD16; không có JD10, JD11. `GET /public/companies` chỉ có Công ty A và Công ty B (không có Công ty C). `GET /public/jobs/{JD10}` và `{JD11}` đều **404** |
| Điểm khớp thật | Xem mục 8: số lấy từ API, thứ tự `sort=match` khác thứ tự "Mới nhất" nên không chỉnh seeder |
| `job_views` bằng SQL | Bắt đầu 0 dòng (mở danh sách và khung xem nhanh không ghi). Mở `/candidate/jobs/{JD12}` bằng `candidate1`: +1 dòng đúng `user_id` của `candidate1` (`277b8034-…4324`); mở lại (tải lại trang): +1 (tổng 2). Khách gọi `GET /public/jobs/{JD13}`: +1 dòng `user_id` NULL (tổng 3). `?track=false` (200), JD10/JD11 (404), `?track=abc` (400), `GET /public/jobs`, và bấm thẻ/rê chuột trong danh sách (đổi `?job=` sang JD15 ở khung xem nhanh): tổng vẫn 3 |
| 6 ảnh minh chứng | Chụp bằng Playwright điều khiển trình duyệt thật trên stack đang chạy, đã xem lại từng ảnh: không lộ token, tên hiển thị `Nguyễn Văn An` (dữ liệu LMS mẫu), không có banner lỗi |

Chưa kiểm hoặc hạn chế: (1) luồng nộp đơn UT-01 trên trang chi tiết chưa chạy với `recruitment-service` thật (chỉ có spec Playwright dùng fixtures); (2) trên `npm run dev` chưa đếm lại số dòng `job_views` mỗi lần mở (đã nêu có thể là 2 do `StrictMode`); (3) ảnh chụp ở viewport 1440x900, chưa chụp mobile.

## 10. Ca kiểm thử và tiêu chí nghiệm thu

| # | Tiêu chí nghiệm thu | Test backend (`company-service`) | Test E2E Playwright (`web/e2e/`) / Kiểm tay |
| --- | --- | --- | --- |
| 1 | Danh sách JD đang tuyển (công khai cho khách và ứng viên, phân trang, điều hướng menu) | `PublicJobApiTest.listShowsOnlyVisibleJobsWithoutToken`, `PublicJobApiTest.publicListIgnoresMissingOrInvalidToken`, `PublicJobApiTest.sortsBySalaryAndPaginates`, `PublicJobApiTest.companiesListActiveOnesWithOpenJobCounts` | `dn04-job-board.spec.ts`: `candidate menu links to the candidate board`, `board is not squeezed by the candidate shell`; `candidate-career.spec.ts`: `loading keeps the search available until job data arrives`, `list error can be retried without losing the search form` |
| 2 | JD chưa duyệt (`PENDING`/`DRAFT`/`REJECTED`/`CLOSED`), JD hết hạn, JD của công ty `LOCKED` không hiện ở danh sách lẫn chi tiết | `PublicJobApiTest.listShowsOnlyVisibleJobsWithoutToken`, `PublicJobApiTest.hiddenJobsStayHiddenUnderEveryFilter`, `PublicJobApiTest.detailHidesJobsCandidatesCannotSee`, `PublicJobMatchSortApiTest.sortMatchKeepsVisibilityRules`, `PublicJobViewApiTest.hiddenJobsReturn404AndRecordNothing`, `DevDataSeederTest.seedsSampleCompaniesAndHrLinksAndIsIdempotent` | Kiểm tay trên stack chạy thật: gọi `GET /api/v1/public/jobs` xác nhận chỉ có 9 JD (không có JD10 hết hạn và JD11 của Công ty C `LOCKED`), mở `/jobs/00000000-0000-0000-0003-000000000010` và `…0011` nhận màn 404 |
| 3 | Lọc theo vị trí, kỹ năng, thành phố, cấp bậc, mức lương, hình thức; kết hợp nhiều bộ lọc và F5 giữ nguyên bộ lọc | `PublicJobApiTest.keywordMatchesTitleCompanyOrSkill`, `PublicJobApiTest.qSkillIdsOnlyWidenKeyword`, `PublicJobApiTest.filtersByPosition`, `PublicJobApiTest.positionEscapesLikeWildcards`, `PublicJobApiTest.skillIdsKeepsJobsWithAnyListedSkill`, `PublicJobApiTest.skillIdsCombineWithOtherFilters`, `PublicJobApiTest.emptySkillIdsMeansNoFilter`, `PublicJobApiTest.invalidSkillIdIsBadRequest`, `PublicJobApiTest.filtersCityLevelModeAndSalary`, `PublicJobMatchScoreApiTest.scoredListRespectsFilters` | `dn04-job-board.spec.ts`: `combined filters survive a reload`, `unknown skill id in the URL is ignored`; `candidate-career.spec.ts`: `search normalizes Vietnamese accents and restores filters through history and refresh` |
| 4 | Nhãn điểm khớp `%` trên thẻ JD (ứng viên thấy điểm khớp đúng bằng DN-06, khách/vai trò khác không thấy, lỗi `profile-service` không làm sập danh sách mặc định) | `PublicJobMatchScoreApiTest.candidateSeesMatchScoreOnList`, `PublicJobMatchScoreApiTest.candidateSeesMatchScoreWithSalarySort`, `PublicJobMatchScoreApiTest.guestHasNoScoreAndProfileIsNotCalled`, `PublicJobMatchScoreApiTest.nonCandidateRolesGetNoScore`, `PublicJobMatchScoreApiTest.profileFailureKeepsListWithoutScores`, `PublicJobMatchScoreApiTest.scoreEqualsDn06EndpointScore`, `JobListMatcherTest.scoresEachJobWithOneProfileCall`, `JobListMatcherTest.jobWithoutSkillsScoresZero`, `JobListMatcherTest.missingVerifiedSkillCountsAsZero`, `JobListMatcherTest.emptyJobIdsSkipsProfileCall`, `JobListMatcherTest.profileFailurePropagates` | `dn04-job-board.spec.ts`: `candidate can sort by best match` (kiểm cả nhãn `% khớp` và màu `jb-match-low`/`mid`/`high`), `guest never sees the match option or scores` |
| 5 | Sắp xếp theo mức phù hợp (`sort=match` đúng thứ tự điểm rồi `createdAt`, phân trang, trần `matchSortLimit`, lỗi 503 có đường về Mới nhất) | `PublicJobMatchSortApiTest.sortMatchOrdersByScoreThenNewest`, `PublicJobMatchSortApiTest.sortMatchPaginates`, `PublicJobMatchSortApiTest.sortMatchRespectsFilters`, `PublicJobMatchSortApiTest.guestSortMatchFallsBackToNewestOrder`, `PublicJobMatchSortApiTest.nonCandidateSortMatchFallsBackToNewestOrder`, `PublicJobMatchSortApiTest.sortMatchReturns503WhenProfileDown`, `PublicJobMatchSortApiTest.candidateWithoutVerifiedSkillsFallsBackToNewestOrder`, `PublicJobMatchSortApiTest.matchSortLimitCapsRankedJobs`, `PublicJobMatchSortApiTest.invalidPagingIsRejectedBeforeScoring` | `dn04-job-board.spec.ts`: `candidate can sort by best match`, `guest never sees the match option or scores`, `match sort unavailable offers a way back to newest` |
| 6 | Chi tiết JD: kỹ năng đạt/thiếu (`MatchScoreCard`) cho ứng viên, lời mời đăng nhập cho khách, thử lại khi 503, và nút Ứng tuyển (kể cả mobile) | `PublicJobApiTest.detailHidesJobsCandidatesCannotSee` (kết hợp `JobMatchApiTest` của DN-06 cho `GET /jobs/{id}/match/me`) | `dn04-job-detail.spec.ts`: `candidate sees the match card on the detail page and in the quick preview`, `guest sees a login prompt and no match request`, `a failing match card does not break the page and can be retried`, `other roles see neither the card nor the prompt`, `mobile sticky apply opens the application dialog on the detail page`; `candidate-career.spec.ts`: `opens job detail and submits the chosen CV`, `quick preview applies without leaving the list`, `mobile detail action and application popup fit a narrow and short screen` |
| 7 | Lượt xem `job_views`: mở trang chi tiết tăng đúng 1 dòng, Back quay lại tăng thêm 1, xem nhanh/prefetch/404/nội bộ không tăng | `PublicJobViewApiTest.openingDetailAddsOneViewForGuest`, `PublicJobViewApiTest.openingDetailStoresUserIdForAnyRole`, `PublicJobViewApiTest.invalidTokenCountsAsGuest`, `PublicJobViewApiTest.eachOpenAddsARow`, `PublicJobViewApiTest.trackFalseDoesNotRecord`, `PublicJobViewApiTest.invalidTrackIsBadRequest`, `PublicJobViewApiTest.hiddenJobsReturn404AndRecordNothing`, `PublicJobViewApiTest.listAndInternalContextDoNotRecord`, `JobViewRecorderTest.recordsGuestViewWithClockTime`, `JobViewRecorderTest.recordsViewForUser`, `JobViewRecorderTest.everyCallAddsARow`, `JobViewRecorderTest.unknownJobIsSwallowed`, `JobViewPersistenceTest.savesViewForGuest`, `JobViewPersistenceTest.deletingJobCascadesToViews`, `JobViewPersistenceTest.rejectsViewForUnknownJob`, `JobViewPersistenceTest.viewedAtIsRequired` | `dn04-job-detail.spec.ts`: `opening the detail page records exactly one tracked view with the user token`, `going back to the page records another view`, `quick preview and hover never record a view`; `dn04-job-board.spec.ts`: `quick preview and prefetch never track a view`; kèm kiểm tay bằng SQL trên PostgreSQL theo mục 7 |
| 8 | Trạng thái rỗng có gợi ý bỏ bớt từng bộ lọc bằng chip và nút Xoá bộ lọc | — (logic hiển thị ở frontend khi API trả `items: []`) | `dn04-job-board.spec.ts`: `empty result lists removable filter chips` |

## 11. Giới hạn và ghi chú

- **Trần 1.000 JD khi sắp theo điểm khớp**: Khi `sort=match`, `company-service` chỉ lấy tối đa `app.job-board.match-sort-limit` (`JOB_BOARD_MATCH_SORT_LIMIT`, mặc định `1000`) JD mới nhất thoả bộ lọc để chấm điểm và xếp hạng trong bộ nhớ; các JD cũ hơn ngoài 1.000 dòng này không nằm trong kết quả và `total` cũng dừng ở số JD đã xếp.
- **Tính điểm trong bộ nhớ, không cache**: Danh sách việc làm không dùng bảng đệm `match_scores` của DN-06 để tránh xếp hạng sai khi `verified_score` của ứng viên ở `profile-service` thay đổi mà không có cơ chế đánh `stale` sang `company-service`.
- **`job_views` không khử trùng lặp và ghi cho mọi người xem**: Mỗi lần mở trang chi tiết (`track=true`) tạo một dòng mới, bao gồm cả khách (`user_id = NULL`), ứng viên F5 nhiều lần hoặc tài khoản `HR`/`STAFF`/`MENTOR`/`ADMIN` mở trang công khai. Việc gộp lượt xem hoặc thống kê người xem duy nhất do UT-05 đảm nhiệm. Ở môi trường `npm run dev`, React `StrictMode` mount hai lần nên có thể sinh 2 dòng cho một lần mở.
- **`job_views.user_id` không có khoá ngoại**: Bảng người dùng nằm ở `identity-service` nên không đặt FK chéo schema; chỉ có khoá ngoại `job_id -> jobs(id) ON DELETE CASCADE` trong cùng schema `company`.
- **ID kỹ năng lạ trên URL tự động bị bỏ qua**: Frontend đối chiếu tham số `skills` trên URL với danh mục `GET /skills` trước khi gọi API, nên ID kỹ năng không còn tồn tại hoặc gõ sai trên URL được lờ đi thay vì làm lỗi trang (còn gọi thẳng `GET /public/jobs` với chuỗi không phải UUID vẫn nhận 400 `BAD_REQUEST`).
- **Staff và Mentor chưa liên quan nghiệp vụ DN-04**: Hai vai trò này chưa có màn hình khai thác `job_views` hay bảng việc làm ứng viên trong phạm vi DN-04 (milestone M7 cùng nhánh chỉ đổi khung menu sang thanh ngang).

## 12. Checklist nộp PR

- [ ] Nhánh `feature/DN-04-job-board-design`, PR **vào `test`** (không vào `main`), tiêu đề `[DN-04] Trang việc làm cho ứng viên: lọc, điểm khớp, lượt xem`
- [x] Có: tài liệu `DN-04-job-board.md` (cách chạy, dữ liệu mẫu, ma trận quyền, giới hạn), cập nhật OpenAPI (`company-openapi.yaml`), dữ liệu mẫu `DevDataSeeder` (Công ty C + JD10–JD16), migrations `V8__job_board_indexes.sql` và `V9__job_views.sql`
- [x] Có đủ test tự động backend (`PublicJobApiTest`, `PublicJobMatchScoreApiTest`, `PublicJobMatchSortApiTest`, `JobListMatcherTest`, `PublicJobViewApiTest`, `JobViewRecorderTest`, `JobViewPersistenceTest`, `DevDataSeederTest`) và E2E (`dn04-job-board.spec.ts`, `dn04-job-detail.spec.ts`) cho các tiêu chí nghiệm thu
- [x] Chạy thật toàn luồng, kiểm `job_views` bằng SQL và chụp 6 ảnh màn hình (`docs/api/screenshots/DN-04/`, điền mục 8 và mục 9)
- [x] Tự chạy `npm run lint` và `npm run build` ở `web/` cùng `mvn -f server/pom.xml clean test`
- [ ] Một bạn trong nhóm review trước, mentor duyệt PR
