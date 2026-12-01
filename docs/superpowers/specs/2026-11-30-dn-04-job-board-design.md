# DN-04 · Trang việc làm cho ứng viên: lọc, điểm khớp, lượt xem

Ngày: 30/11/2026. Trạng thái: đã duyệt, đang thực hiện trên nhánh `feature/DN-04-job-board-design` (PR vào `test`) (phương án đã chọn: tính điểm tại chỗ; trang ứng viên ở `/candidate/jobs`; menu Staff/Mentor làm chung nhánh DN-04).

## 1. Mục tiêu và lý do

Ứng viên tìm việc, lọc nhanh và **thấy ngay mức phù hợp với mình**. Khách chưa đăng nhập vẫn xem được; ứng viên đã đăng nhập có thêm % khớp trên từng thẻ, sắp được theo "Phù hợp nhất", và ở trang chi tiết thấy kỹ năng đạt/thiếu (component DN-06) cùng nút Ứng tuyển (UT-01). Mỗi lần mở chi tiết JD ghi một dòng `job_views` để UT-05 dùng.

Kèm theo (yêu cầu thêm của người dùng, không thuộc DN-04): đổi khung điều hướng của **Staff** và **Mentor** sang thanh ngang giống HR. Làm ở milestone M7, cùng nhánh và cùng PR `[DN-04]` (người dùng quyết định); mô tả PR ghi rõ đây là phần thêm ngoài phạm vi DN-04.

### Tiêu chí nghiệm thu (từ đề bài)

1. JD `PENDING`, JD hết hạn, JD của công ty bị khoá → không hiện (danh sách lẫn chi tiết).
2. Kết hợp nhiều bộ lọc ra đúng; F5 vẫn giữ bộ lọc.
3. Sắp "Phù hợp nhất" đúng thứ tự điểm khớp.
4. Mở chi tiết JD → `job_views` tăng.
5. Không có kết quả → trạng thái rỗng có gợi ý bỏ bớt bộ lọc.
6. PR có cách chạy, dữ liệu mẫu, ảnh màn hình; OpenAPI cập nhật endpoint mới. Một bạn review trước, mentor duyệt.

### Không làm (non-goals)

- Không tạo đường `GET /jobs` công khai: `/jobs/**` là của HR (DN-02 đã chốt), trang công khai dùng `/public/jobs` (UI-01). Đề bài ghi `GET /jobs` → ghi rõ trong PR là đã mở rộng `/public/jobs`.
- Không đổi công thức điểm khớp (`docs/matching.md`), không sửa `MatchService`/`MatchCalculator` của DN-06.
- Không ghi bảng đệm `match_scores` khi tính điểm cho danh sách.
- Không làm thống kê lượt xem (UT-05), không khử trùng lặp lượt xem.
- Không đổi khung điều hướng của ADMIN.
- Không full-text search; tìm theo tiêu đề bằng `LIKE` như hiện có.

### Anti-goals (làm vậy là hỏng dù chạy được)

- Một JD không được phép hiển thị lại sai luật hiển thị chỉ vì đi qua nhánh `sort=match` (nhánh này tải dữ liệu theo đường khác).
- Profile-service lỗi không được làm sập trang danh sách khi sắp Mới nhất.
- Lượt xem không được tăng vì hover/prefetch, vì thẻ được chọn sẵn, hay vì React Query tự tải lại.
- Không gọi `/jobs/{id}/match/me` cho từng thẻ (N+1, không sắp được qua các trang).

### Chạm tài liệu chung

**Không** chạm `docs/mock-contract.md` hay `docs/conventions.md`. Sẽ sửa: `docs/api/company-openapi.yaml`, `docs/architecture/service-conventions.md` (dòng mô tả đường công khai, nếu thêm tham số đáng nêu), tài liệu mới `docs/api/DN-04-job-board.md` + `docs/api/DN-04.http`, `docs/database/erd.md` (bảng `job_views`).

## 2. Hiện trạng (đã có từ UI-01, DN-02, DN-06, DN-07)

| Thành phần | Đã có | DN-04 thêm |
| --- | --- | --- |
| `GET /public/jobs` (`PublicJobController`, `PublicJobServiceImpl`, `PublicJobSpecifications`) | luật hiển thị `visible(today)` (APPROVED, `deadline >= hôm nay` hoặc null, công ty ACTIVE); lọc `q`, `skillIds` (OR với `q`), `city`, `level`, `workMode`, `type`, `salaryFrom/To`, `companyId`; `sort=newest|salary`; phân trang | `position`, `skillIds` thành bộ lọc riêng, `qSkillIds`, `matchScore`, `sort=match` |
| `GET /public/jobs/{id}` | chi tiết + công ty + kỹ năng; 404 khi không hiển thị | ghi `job_views`, tham số `track` |
| Index | `jobs(status, deadline)` (V6), `jobs(company_id, status, updated_at)` (V3) | `jobs(city)`, `job_skills(skill_id)` |
| `CompanySecurityConfig` | `permitAll` GET `/public/jobs`, `/public/jobs/*`; token hợp lệ vẫn qua JWT filter nên principal có mặt khi ứng viên đăng nhập | không đổi |
| DN-06 | `MatchCalculator` (thuần, không I/O), `ProfileSkillClient.verifiedScores(userId, authorization)`, `GET /jobs/{id}/match/me`, `MatchScoreCard`, `useMyJobMatch` | dùng lại |
| FE `/jobs` | `JobBoard` (lọc trên URL, xem nhanh bên phải, rỗng/lỗi/tải), `JobDetailPage`, `ApplyButton`, `PublicHeader` | dùng lại cho `/candidate/jobs` |
| FE `/candidate/jobs` | `CandidateJobs` cũ, chỉ chạy khi có `NEXT_PUBLIC_JOB_API_PATH` | thay bằng `JobBoard` |
| Khung | `CandidateShell` = `PublicHeader` + footer (thanh ngang); `HrShell` thanh ngang; `MentorShell` sidebar; `StaffShell` topbar + rail icon | M7 |

Lưu ý: `api.ts` tự gắn bearer token, nên trang `/jobs` khi ứng viên đã đăng nhập cũng gửi token → backend trả `matchScore` ở cả `/jobs` lẫn `/candidate/jobs`.

## 3. Các phương án đã cân nhắc

### Tính % khớp cho danh sách

| Phương án | Đánh đổi | Kết quả |
| --- | --- | --- |
| **1. Tính tại chỗ trong company-service** — mỗi request gọi profile-service **một lần** lấy điểm xác minh, tải kỹ năng các JD khớp bộ lọc, chạy `MatchCalculator` trong bộ nhớ; `sort=match` sắp toàn bộ tập lọc rồi mới cắt trang (giới hạn 1.000 JD). Giống DN-03. | Điểm luôn đúng; không đụng bảng đệm. Chi phí tăng theo số JD đang mở (hiện vài chục–vài trăm, chấp nhận được). | **Người dùng chọn** |
| 2. Đọc bảng đệm `match_scores`, sắp bằng SQL | Nhanh khi rất nhiều JD; nhưng đổi `verified_score` không đánh `stale` → thứ tự sai (DN-06 đã cảnh báo) | Loại |
| 3. Mỗi thẻ gọi `/jobs/{id}/match/me` | N+1 request, không sắp được qua trang, ghi đệm hàng loạt | Loại |

### Vị trí trang việc làm của ứng viên

| Phương án | Kết quả |
| --- | --- |
| **A. `/candidate/jobs` dùng lại `JobBoard` trong `CandidateShell`; `/jobs` giữ cho khách; bỏ `CandidateJobs` cũ** | **Người dùng chọn** |
| B. Menu ứng viên trỏ thẳng `/jobs` | Loại |

### Điểm khớp chi tiết ở trang chi tiết

Giữ lời gọi riêng `GET /jobs/{id}/match/me` (DN-06) thay vì nhúng vào `PublicJobDetail`: khách không cần, lỗi profile-service không làm hỏng trang chi tiết, hook và component đã có. (Quyết định của Claude; đề bài ghi "chi tiết + điểm khớp chi tiết" — được đáp ứng ở mức trang, không ở mức một response.)

### Khung thanh ngang Staff/Mentor

Tổng quát hoá `HrShell` thành một shell thanh ngang dùng chung (HR, STAFF, MENTOR), thay vì dùng `PublicHeader` (header công khai đi kèm footer và link "Việc làm IT/Công ty", không hợp khung làm việc). (Quyết định của Claude.)

## 4. Thiết kế chi tiết

### 4.1 Cơ sở dữ liệu (company-service)

`V8__job_board_indexes.sql`:

```sql
CREATE INDEX idx_jobs_city ON jobs (city);
CREATE INDEX idx_job_skills_skill_id ON job_skills (skill_id);
```

Ghi chú cho reviewer: `idx_jobs_city` theo đề bài; lọc thành phố hiện là `LIKE '%x%'` trên `lower(city)` nên index này không được dùng cho lọc khớp một phần — ghi rõ trong tài liệu, không đổi cách lọc. `idx_job_skills_skill_id` phục vụ subquery lọc kỹ năng.

`V9__job_views.sql`:

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `id` | UUID, PK | |
| `job_id` | UUID NOT NULL, FK → `jobs(id)` ON DELETE CASCADE | |
| `user_id` | UUID NULL | `sub` của JWT nếu có (mọi vai trò); khách = NULL. Không có FK chéo schema |
| `viewed_at` | TIMESTAMP WITH TIME ZONE NOT NULL | lấy từ bean `Clock` (không viết `TIMESTAMPTZ` vì H2 trong test không hiểu) |

Index `idx_job_views_job_viewed (job_id, viewed_at)` cho UT-05. SQL chạy được trên PostgreSQL và H2 `MODE=PostgreSQL`, không ghi tên schema (theo các migration trước). Entity `JobView` + `JobViewRepository`. Cập nhật `docs/database/erd.md`.

Số migration: kiểm tra lại trên nhánh `test` lúc bắt đầu thực thi; nếu nhánh khác đã chiếm V8/V9 thì dời số (DN-03 từng gặp xung đột migration giữa các nhánh).

### 4.2 `GET /public/jobs` — tham số

| Tham số | Nghĩa | Thay đổi |
| --- | --- | --- |
| `q` | tiêu đề, vị trí hoặc tên công ty chứa `q` (không phân biệt hoa thường) **hoặc** JD có một trong `qSkillIds` | giữ |
| `qSkillIds` | id kỹ năng do frontend đổi từ từ khoá `q` (chỉ OR với `q`) | **mới** — thay nghĩa cũ của `skillIds` |
| `position` | `position` chứa chuỗi (không phân biệt hoa thường, thoát ký tự LIKE như `city`) | **mới** |
| `skillIds` | bộ lọc kỹ năng: JD có **ít nhất một** kỹ năng trong danh sách (bắt buộc hay ưu tiên đều tính); AND với các bộ lọc khác | **đổi nghĩa** |
| `city`, `level`, `workMode`, `type`, `salaryFrom/To`, `companyId` | như cũ | giữ |
| `sort` | `newest` (mặc định) \| `salary` \| `match` | **thêm `match`** |
| `page`, `size` | page từ 1, size ≤ 100 | giữ |

Đổi nghĩa `skillIds` là thay đổi phá vỡ với client duy nhất (`job-board.service.ts`) → đổi frontend trong **cùng milestone** (M1).

`PublicJobItem` thêm `Integer matchScore` (0–100, null khi không tính). Thêm `level` của thẻ đã có; thẻ cần `city` và `deadline` (đã có).

### 4.3 Điểm khớp trên danh sách

Ai được tính: principal có mặt **và** vai trò `CANDIDATE`. Khách và vai trò khác → `matchScore = null`; `sort=match` được coi như `newest` (không lỗi, để F5 sau khi đăng xuất không vỡ trang).

Luồng (lớp mới, ví dụ `JobListMatcher` trong `service/impl`, không `@Transactional` bao lời gọi HTTP — theo mẫu `MatchServiceImpl`):

1. **`sort=newest|salary`:** truy vấn trang như cũ. Nếu là ứng viên: gọi `profileSkills.verifiedScores(userId, authorization)` một lần, tải `job_skills` của các JD trong trang (đã có `findByJobIdIn`), tính `MatchCalculator.calculate(...)` cho từng JD, gán `matchScore`. Profile-service lỗi (`EXTERNAL_UNAVAILABLE`) → log mức warn, trả trang với `matchScore = null` (không 503).
2. **`sort=match` (ứng viên):** gọi profile trước; lỗi → 503 `EXTERNAL_UNAVAILABLE` "Không tính được mức phù hợp, vui lòng thử lại hoặc sắp theo Mới nhất." Tải **id + createdAt** của mọi JD khớp **cùng `Specification`** (luật `visible` + bộ lọc) — không viết truy vấn riêng để không lệch luật hiển thị; tối đa 1.000 dòng theo `newest`. Tải `job_skills` của các id đó một lần, tính điểm, sắp `score` giảm dần → `createdAt` giảm dần → `id`. Cắt trang trong bộ nhớ, rồi tải đủ `Job` + công ty + kỹ năng cho các id của trang (giữ thứ tự đã sắp). `total` = số JD đã xếp (tối đa bằng giới hạn), để nút "Xem thêm" của frontend (tải khi `page*size < total`) không gọi các trang rỗng.
3. Tên kỹ năng không cần cho điểm: truyền `skillId.toString()` làm `skillName`, **không** gọi danh mục kỹ năng.
4. JD không có kỹ năng → `MatchCalculator` trả 0 → `matchScore = 0`.

Vượt 1.000 JD: phần ngoài 1.000 JD mới nhất không được xếp — chấp nhận ở quy mô hiện tại; ghi trong tài liệu. (Giới hạn là quyết định của Claude, đặt thành hằng số/cấu hình `app.job-board.match-sort-limit`.)

### 4.4 `GET /public/jobs/{id}` — lượt xem

- Tham số mới `track` (boolean, mặc định `true`). `true` → sau khi tìm thấy JD hiển thị được, ghi một dòng `job_views (job_id, user_id = principal?.userId, viewed_at = now)`. JD không hiển thị (404) → không ghi.
- Ghi lượt xem **không được làm hỏng response**: lỗi khi ghi → log warn, vẫn trả 200. Đọc JD vẫn `readOnly`; ghi lượt xem chạy transaction riêng.
- Không khử trùng lặp: mỗi lần mở là một dòng; UT-05 tự gộp.
- Endpoint nội bộ `application-context` và mọi luồng ứng tuyển **không** ghi lượt xem (giữ hợp đồng UT-01).

Frontend quyết định khi nào `track=true` (mục 4.6).

### 4.5 Frontend — danh sách (`JobBoard`)

- `/candidate/jobs/page.tsx` và `/candidate/jobs/[jobId]/page.tsx` render `JobBoard basePath="/candidate/jobs"` và `JobDetailPage basePath="/candidate/jobs"`. Xoá `CandidateJobs`, `candidate-job-list`, `candidate-job-detail`, `candidate-job.service.ts` và biến `NEXT_PUBLIC_JOB_API_PATH` trong `.env.example` **nếu không còn nơi nào dùng** (grep trước khi xoá; `career.css` có thể còn được `ApplyButton` dùng).
- `PublicHeader`: với ứng viên đã đăng nhập, mục "Việc làm IT" trỏ `/candidate/jobs`; khách vẫn `/jobs`. Đặt `NEXT_PUBLIC_JOB_PAGE_PATH` mặc định thành `/candidate/jobs` trong `.env.example` để link "Xem việc làm" của `applicationLinks` khớp.
- Thanh lọc thêm:
  - **Vị trí**: ô nhập chữ trong form tìm kiếm cạnh từ khoá; áp dụng khi Enter/bấm Tìm (như `q`). URL `position`.
  - **Kỹ năng**: chọn nhiều từ danh mục `GET /skills` (đã tải sẵn trong `jobBoardService.skillCatalog`). URL `skills=<id>,<id>`; id không còn trong danh mục bị bỏ qua khi đọc URL.
  - Giữ các lọc hiện có (cấp bậc, hình thức, loại, lương, thành phố).
- Sắp: "Mới nhất", "Lương cao nhất", "Phù hợp nhất" (chỉ hiện khi người dùng là ứng viên; khách mở URL `sort=match` → hiển thị như Mới nhất). URL `sort`.
- Thẻ JD: thêm nhãn "% khớp" khi `matchScore != null` (màu theo ngưỡng DN-06: < 50 đỏ, 50–79 vàng, ≥ 80 xanh, luôn kèm chữ số). Đảm bảo thẻ có logo, tiêu đề, công ty, địa điểm, hạn nộp.
- Trạng thái rỗng khi có lọc: liệt kê các bộ lọc đang bật thành chip có nút bỏ từng cái, cộng nút "Xoá bộ lọc" (hiện đã có câu gợi ý + nút xoá; bổ sung chip để "gợi ý bỏ bớt bộ lọc" cụ thể).
- `hasFilters` và `clearAll` tính cả `position`, `skills`.
- Lỗi 503 khi `sort=match` → khung lỗi có thêm nút "Sắp theo Mới nhất".
- Query key của danh sách phải gồm trạng thái đăng nhập/userId, để đăng nhập/đăng xuất không dùng lại cache thiếu/thừa `matchScore`.

### 4.6 Frontend — chi tiết và lượt xem

- `JobDetailView` (cả `page` và `preview`): khi là ứng viên, hiện `MatchScoreCard` với `useMyJobMatch(job.id)` (kỹ năng đạt/thiếu). Khách: một dòng "Đăng nhập để xem mức phù hợp" dẫn `/login`. Nút Ứng tuyển giữ `ApplyButton`.
- `useMyJobMatch` đặt `retry: false` (bỏ qua mặc định tự thử lại 5xx của `QueryProvider`): `match/me` phụ thuộc profile-service, khi 503 `EXTERNAL_UNAVAILABLE` phải hiện lỗi ngay trong `MatchScoreCard` kèm nút "Thử lại" thủ công thay vì tự thử lại ngầm. Lỗi điểm khớp không làm hỏng tiêu đề tin, nút Ứng tuyển hay phần còn lại. (Quyết định của Claude, M5: nếu giữ auto-retry thì một lần 503 đơn lẻ sẽ bị nuốt và nút "Thử lại" không bao giờ xuất hiện.)
- Định nghĩa một lượt xem: **mỗi lần trang chi tiết JD được mở** (điều hướng tới, F5, Back quay lại đều tính). Khung xem nhanh bên phải danh sách **không** tính lượt xem (quyết định của Claude: nghĩa rõ ràng cho UT-05, không phụ thuộc cache; trên mobile bấm thẻ vốn đã mở trang chi tiết).
- Quy tắc `track`:
  - Trang chi tiết (`JobDetailPage`): `track=true`, query key riêng (khác key của prefetch/xem nhanh), `gcTime: 0` để mỗi lần mount trang đều gửi đúng một request mới, `refetchOnWindowFocus: false`, `staleTime: Infinity` để không tự tải lại trong lúc đang ở trang. Có thể hiện ngay dữ liệu cache từ prefetch làm `placeholderData` trong lúc chờ.
  - Khung xem nhanh, prefetch khi hover/focus (`usePrefetchBoardJob`), "Việc làm tương tự", trang công ty → `track=false`.
  - Dev StrictMode có thể ghi hai lần khi mount — chấp nhận (chỉ ở dev), ghi trong tài liệu.

### 4.7 Dữ liệu mẫu (DevDataSeeder, profile `dev`)

Seeder hiện có JD1–JD9 (công ty A, B). Thêm để minh hoạ nghiệm thu:

- Một JD `APPROVED` đã hết hạn (đặt `deadline` quá khứ trực tiếp trong seeder, bỏ qua validation API).
- Một công ty `LOCKED` (công ty C) có một JD `APPROVED` còn hạn.
- Vài JD `APPROVED` ở các thành phố, cấp bậc, kỹ năng khác nhau để lọc kết hợp và sắp "Phù hợp nhất" có thứ tự rõ với ứng viên mẫu có điểm kỹ năng (profile `PROFILE_DEMO_DATA_ENABLED=true`).

Kiểm tra trước: test nào đếm số JD/công ty của seeder, `jdCount` DN-05, tài liệu DN-06 trích JD6/JD7 — giữ nguyên id cũ, chỉ thêm id mới.

### 4.8 Khung thanh ngang Staff/Mentor (M7)

- Tách `HrShell` thành shell thanh ngang dùng chung nhận: nhãn thương hiệu, danh sách mục **hoặc nhóm** (nhóm nhiều mục → menu thả xuống), nhãn vai trò ở menu tài khoản, có/không mục "Đổi mật khẩu" (HR có; Staff/Mentor đăng nhập qua LMS nên không có — như `role-shells.tsx` hiện ghi), menu mobile dạng popover như HR.
- **Staff**: dùng `ROLE_NAV_GROUPS.STAFF` — Tổng quan · Duyệt ▾ (Duyệt hồ sơ, Duyệt JD, Mở liên hệ) · Đơn ứng tuyển · Doanh nghiệp · Ghép thực tập · Hệ thống ▾ (Đồng bộ dữ liệu, Báo cáo, Nhật ký liên hệ). Nhóm một mục hiện thành link thẳng.
- **Mentor**: Tổng quan · Lịch phỏng vấn · Đánh giá.
- **Admin**: giữ `AdminShell` sidebar. Gỡ `MentorShell`, `StaffShell` và CSS rail/sidebar không còn dùng khỏi `role-shells.tsx`/`role-shells.css`/`manager-shell.css` (grep trước).
- Trạng thái "đang chọn" của nhóm: nhóm sáng khi trang hiện tại thuộc một mục trong nhóm.
- Mục đang chọn, focus bàn phím, Esc đóng menu thả xuống, `aria-current="page"` như HR.

```
[Logo · CÁN BỘ TUYỂN DỤNG]  Tổng quan  Duyệt ▾  Đơn ứng tuyển  Doanh nghiệp  Ghép thực tập  Hệ thống ▾   [Avatar ▾]
[Logo · MENTOR]  Tổng quan  Lịch phỏng vấn  Đánh giá                                                  [Avatar ▾]
```

Ở bề rộng mà thanh Staff không đủ chỗ (khoảng < 1200px), chuyển sang nút menu như mobile thay vì tràn ngang — builder đo thực tế và chọn ngưỡng.

## 5. Milestones

Mỗi milestone chạy và kiểm được riêng, theo thứ tự. M1–M7 cùng nhánh, cùng PR `[DN-04]`; M7 là commit riêng (ví dụ `feat(DN-04): thanh menu ngang cho staff va mentor`) để reviewer tách được. Nhánh `feature/DN-04-job-board` tạo từ `test`, PR vào `test` (đề bài ghi `develop`, repo dùng `test`).

### M1 — Bộ lọc mới và index (BE + sửa client FE)

1. Migration `V8__job_board_indexes.sql`.
2. `PublicJobSpecifications`: `positionContains`, `anySkill(skillIds)`; `keyword` nhận `qSkillIds`.
3. `PublicJobController`/`JobQuery`: tham số `position`, `qSkillIds`, `skillIds` nghĩa mới.
4. `job-board.service.ts`: gửi kỹ năng từ từ khoá qua `qSkillIds` (giữ tìm theo kỹ năng của `/jobs` hoạt động).
5. Test `PublicJobApiTest`: `position`; `skillIds` AND với `city`/`level`; `q` + `qSkillIds`; kết hợp nhiều bộ lọc; JD PENDING/hết hạn/công ty LOCKED không hiện dưới mọi bộ lọc.
6. OpenAPI: tham số mới, đổi mô tả `skillIds`.

Kiểm: `mvn -f server/pom.xml -pl services/company-service -am test`; `/jobs` tìm "java" vẫn ra JD có kỹ năng Java.

### M2 — `matchScore` và `sort=match` (BE)

1. `PublicJobItem.matchScore`.
2. Lớp tính điểm danh sách (mục 4.3), chỉ cho `CANDIDATE`.
3. Nhánh `newest|salary`: gán điểm cho trang; profile lỗi → null.
4. Nhánh `match`: tải id theo cùng Specification (giới hạn cấu hình), sắp, cắt trang, nạp chi tiết theo thứ tự; profile lỗi → 503.
5. Khách/vai trò khác + `sort=match` → như `newest`, `matchScore` null.
6. Test: thứ tự `sort=match` đúng điểm (mock `ProfileSkillClient`), hoà điểm theo `createdAt`; phân trang trang 2 đúng; `total` đúng; luật hiển thị giữ ở nhánh match; khách không có điểm; profile lỗi ở hai nhánh; điểm trên danh sách bằng điểm của `GET /jobs/{id}/match/me` cho cùng dữ liệu.
7. OpenAPI: `sort=match`, `matchScore`, 503.

### M3 — `job_views` (BE)

1. Migration `V9__job_views.sql`, entity, repository.
2. Ghi lượt xem trong `get` khi `track != false`, transaction riêng, lỗi không làm hỏng response.
3. Test: mở chi tiết → +1 dòng (khách `user_id` null, ứng viên có `user_id`); `track=false` không ghi; JD không hiển thị → 404 và không ghi; `application-context` không ghi.
4. OpenAPI `track`; `erd.md`.

### M4 — Trang việc làm ứng viên (FE danh sách)

1. `/candidate/jobs` + `[jobId]` dùng `JobBoard`/`JobDetailPage`; dọn `CandidateJobs` cũ và biến môi trường không dùng.
2. `PublicHeader` trỏ "Việc làm IT" của ứng viên về `/candidate/jobs`; `.env.example`.
3. Lọc Vị trí và Kỹ năng (URL `position`, `skills`), cập nhật `BoardFilters`, `readFilters`, `hasFilters`, `clearAll`.
4. Sắp "Phù hợp nhất" (chỉ ứng viên), lỗi 503 có nút về Mới nhất.
5. Nhãn % khớp trên `JobCard`; query key gồm userId.
6. Trạng thái rỗng có chip bỏ từng bộ lọc.
7. Playwright: kết hợp lọc + F5 giữ lọc; sắp Phù hợp nhất; rỗng có gợi ý (fixture API theo mẫu `candidate-career-fixtures.ts`).

Kiểm: `npm run type-check`, `npm run lint`, `npm run build`, e2e mới.

### M5 — Chi tiết JD (FE)

1. `MatchScoreCard` trong `JobDetailView` cho ứng viên; dòng mời đăng nhập cho khách.
2. Tham số `track` trong `jobBoardService`/hooks; query key riêng, `gcTime: 0` cho trang chi tiết; xem nhanh/prefetch/tương tự dùng `track=false`.
3. Kiểm tra `ApplyButton` hoạt động ở `/candidate/jobs/{id}`.
4. Playwright: mở chi tiết gửi đúng một request `track=true`; rời trang rồi quay lại (Back) gửi thêm một; hover thẻ và bấm thẻ ở khung xem nhanh không gửi `track=true`.

### M6 — Dữ liệu mẫu, tài liệu, minh chứng PR

1. Bổ sung `DevDataSeeder` (mục 4.7) và kiểm test/tài liệu phụ thuộc seeder.
2. `docs/api/DN-04-job-board.md` (mục tiêu, API, quyền, cách chạy, dữ liệu mẫu, giới hạn 1.000, ghi chú `idx_jobs_city`, đường `/public/jobs` thay `/jobs`).
3. `docs/api/DN-04.http`.
4. Cập nhật mục "Ngoài phạm vi"/tham chiếu DN-04 trong `DN-02-jobs.md`, `DN-07-job-review.md` nếu còn ghi "chưa làm"; `service-conventions.md` nếu cần.
5. Chạy toàn bộ: `mvn -f server/pom.xml clean test`; FE lint/build; chạy thật theo hướng dẫn và kiểm `job_views` bằng SQL.
6. Ảnh màn hình (`docs/api/screenshots/`): danh sách khách, danh sách ứng viên có %, sắp Phù hợp nhất, lọc kết hợp, rỗng, chi tiết có kỹ năng đạt/thiếu.

### M7 — Thanh ngang Staff/Mentor (FE, cùng PR DN-04)

1. Tách shell thanh ngang dùng chung từ `HrShell` (mục, nhóm thả xuống, mobile popover, menu tài khoản tuỳ chọn đổi mật khẩu).
2. HR chuyển sang shell chung, giao diện không đổi.
3. Staff dùng shell chung với `ROLE_NAV_GROUPS.STAFF`.
4. Mentor dùng shell chung.
5. Gỡ `StaffShell`, `MentorShell` và CSS không dùng; `app-shell.tsx` cập nhật.
6. Kiểm bề rộng chuyển sang nút menu.
7. Playwright: điều hướng Staff qua menu thả xuống, Mentor qua link, mobile; chạy lại `hr-workspace.spec.ts`, `ut02-staff-applications.spec.ts`, `hs06-staff-review.spec.ts`.
8. Ảnh màn hình trước/sau.

## 6. Để lại cho builder

- Tên lớp/hàm cụ thể, cách chia component nhỏ, ngưỡng px chuyển menu Staff.
- Cách hiển thị chọn nhiều kỹ năng (dùng component sẵn có của `ui/` nếu có; không thêm thư viện).
- Cách đếm `total` ở nhánh `sort=match` (count Specification hoặc kích thước danh sách id nếu chưa chạm giới hạn).

## 7. Quyết định của Claude (người dùng kiểm khi đọc)

1. Mở rộng `/public/jobs` thay vì tạo `GET /jobs` công khai.
2. `skillIds` = ít nhất một kỹ năng; kỹ năng từ từ khoá chuyển sang `qSkillIds`.
3. `position` khớp một phần, ô nhập chữ.
4. Khách: không có điểm, `sort=match` coi như Mới nhất.
5. Profile lỗi: Mới nhất vẫn trả (không điểm); Phù hợp nhất → 503.
6. Giới hạn 1.000 JD khi sắp theo điểm.
7. Điểm chi tiết gọi riêng `/jobs/{id}/match/me`.
8. `job_views` ghi cho mọi người xem (kể cả HR/STAFF đăng nhập), không khử trùng lặp; một lượt = một lần mở trang chi tiết, khung xem nhanh không tính; tham số `track` để frontend loại prefetch/xem nhanh.
11. `sort=match`: `total` bị chặn ở giới hạn 1.000 cho khớp với số JD được xếp.
9. Giữ "Lương cao nhất" bên cạnh hai cách sắp của đề bài.
10. Thanh ngang Staff/Mentor theo kiểu HR, Admin giữ nguyên.
