# DN-07 · Cán bộ duyệt JD, quản lý doanh nghiệp

| Mục | Giá trị |
| --- | --- |
| Mã task | DN-07 |
| Service | `company-service` (cổng 8085) qua `api-gateway`; `identity-service` (cổng 8081) thêm cờ khoá theo công ty và API nội bộ `POST /internal/users/company-lock` |
| Frontend | `/staff/jobs` + `/staff/jobs/[id]` (Duyệt JD — màn của UI-01, DN-07 thêm nút "Đóng JD"), `/staff/companies/[id]` (khoá / mở khoá công ty, tab "JD của công ty", "Lịch sử thao tác") trong `web/src/app/(pages)/(app)/staff`; trang việc làm công khai `/jobs`, `/companies` của UI-01 |
| Phụ thuộc | **UI-01** (nền: trang việc làm công khai `/public/**`, hàng chờ và màn duyệt `/staff/jobs**`), DN-02 (bảng `jobs`, vòng đời của HR), DN-05 (màn doanh nghiệp, khoá riêng HR, `HrLockedFilter`), DN-06 (điểm khớp, `match_scores`) |
| OpenAPI | [company-openapi.yaml](company-openapi.yaml) (tag `public-job`, `staff-job`, `staff`, `job`), [identity-openapi.yaml](identity-openapi.yaml) (tag `internal`) |
| Request mẫu | [DN-07.http](DN-07.http) |
| Thiết kế | [2026-11-19-dn-07-job-review-company-lock-design.md](../superpowers/specs/2026-11-19-dn-07-job-review-company-lock-design.md) |

## 1. Mục tiêu

- **Cán bộ (`STAFF`)** kiểm soát JD trước khi ứng viên thấy: hàng chờ, duyệt, trả lại (bắt buộc lý do), đóng JD đang tuyển (bắt buộc lý do). Quản trị (`ADMIN`) **không** truy cập màn này (xem mục 4.4).
- **Khoá / mở khoá công ty** vi phạm: HR của công ty bị khoá không đăng nhập được (kể cả token đang còn hạn), JD của công ty biến khỏi trang việc làm; mở khoá là mọi thứ trở lại.
- **Lịch sử thao tác** của cán bộ trên từng công ty: người làm, thời điểm, hành động, JD, lý do.
- **Job hằng ngày** tự đóng JD đang tuyển đã quá hạn nộp.

### UI-01 là nền

Trong lúc làm DN-07, task **UI-01** đã merge vào `test` phần trùng phạm vi, và người dùng chốt lấy UI-01 làm nền:

| Phần | Thuộc về |
| --- | --- |
| Trang việc làm công khai `GET /public/jobs`, `GET /public/jobs/{id}`, `GET /public/companies[/{id}]`, quy tắc "ứng viên thấy JD nào"; trang web `/jobs`, `/jobs/{jobId}`, `/companies`, `/companies/{companyId}` | **UI-01** |
| Hàng chờ và màn duyệt của cán bộ: `GET /staff/jobs`, `GET /staff/jobs/summary`, `GET /staff/jobs/{id}`, `POST /staff/jobs/{id}/approve` và `/reject` (UI-01 ban đầu là `STAFF_OR_ADMIN`, nay **chỉ `STAFF`** — xem mục 4.4); trang `/staff/jobs`, `/staff/jobs/[id]` | **UI-01** |
| `POST /staff/jobs/{id}/close` kèm lý do + nút "Đóng JD" trên màn duyệt | **DN-07** |
| Ghi `company_actions` (`APPROVE_JD`, `REJECT_JD`, `CLOSE_JD`) cho mọi thao tác JD của cán bộ | **DN-07** |
| Mã lỗi `JOB_EXPIRED`, `ReasonRules` (lý do bắt buộc, trim, 1–1000 ký tự) | **DN-07** |
| Khoá / mở khoá công ty, cờ `users.company_locked_at` của identity, `HrLockedFilter`, `GET /staff/companies/{id}/history` và tab "Lịch sử thao tác", tab "JD của công ty" | **DN-07** |
| Job tự đóng JD quá hạn (`JobAutoCloseScheduler`) | **DN-07** |

Chi tiết JD của HR **vẫn là `GET /jobs/{id}`** (bản nháp DN-07 từng dời sang `GET /companies/me/jobs/{id}`, nay huỷ: đường công khai nằm ở `/public/**` nên không còn tranh chấp).

Tiêu chí nghiệm thu:

1. JD `PENDING` không hiện ở trang việc làm; duyệt xong thì hiện.
2. Trả lại không có lý do → 400; HR thấy lý do, sửa và gửi lại được.
3. Khoá công ty A → JD của A biến khỏi trang việc làm, hr1 không đăng nhập được; mở khoá → hiện lại.
4. Lịch sử ghi người làm, thời điểm, lý do.
5. Duyệt JD đang `DRAFT` → lỗi, không duyệt được: **409** `INVALID_JOB_STATUS` "JD vẫn là bản nháp, HR chưa gửi duyệt nên cán bộ không xử lý được." (giống `REJECTED`/`APPROVED`/`CLOSED`), áp dụng cho cả `reject` và `close`. 404 chỉ còn cho id không có trong DB. JD nháp vẫn **không** hiện ở `GET /staff/jobs`, `/staff/jobs/summary` và `GET /staff/jobs/{id}` (xem chi tiết vẫn 404).
6. PR vào `test` có cách chạy, dữ liệu mẫu, ảnh màn hình; OpenAPI cập nhật endpoint mới; làm đủ DB, BE, FE.

Ngoài phạm vi: điểm khớp trên trang việc làm (`matchScore`, `sort=match`) và `job_views` (đã làm ở [DN-04](DN-04-job-board.md)); email báo HR khi JD được duyệt / trả lại / đóng; ADMIN khoá công ty (chỉ `STAFF`); ghi lịch sử cho việc hệ thống tự đóng JD; trạng thái "Tạm dừng". DN-07 **không sửa** trang `/candidate/jobs` (thuộc DN-04).

## 2. Cơ sở dữ liệu

Sơ đồ ở [erd.md](../database/erd.md). SQL chạy được trên cả PostgreSQL và H2 `MODE=PostgreSQL`, không ghi tên schema.

### company-service — `V6__job_review.sql`

(V5 là `V5__drop_english_skill.sql` của HS-04.)

`company_actions` — lịch sử thao tác của cán bộ, chỉ thêm, không sửa, không xoá:

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `id` | UUID, PK | |
| `company_id` | UUID, NOT NULL, FK → `companies.id` | chỉ mục `idx_company_actions_company_created (company_id, created_at)` cho trang lịch sử |
| `action` | VARCHAR(12), NOT NULL | CHECK `LOCK`, `UNLOCK`, `APPROVE_JD`, `REJECT_JD`, `CLOSE_JD` |
| `target_id` | UUID | id JD với `*_JD`; NULL với `LOCK`/`UNLOCK`. Không FK (giữ lịch sử kể cả khi sau này có xoá JD) |
| `reason` | VARCHAR(1000) | bắt buộc ở tầng API với `LOCK`, `REJECT_JD`, `CLOSE_JD` |
| `staff_id` | UUID, NOT NULL | userId cán bộ lấy từ JWT |
| `created_at` | TIMESTAMPTZ, NOT NULL, mặc định `CURRENT_TIMESTAMP` | |

Cùng migration:

- `CREATE INDEX idx_jobs_status_deadline ON jobs (status, deadline)` cho trang việc làm công khai và job tự đóng (DN-04 không tạo lại).
- Backfill `UPDATE jobs SET reviewed_at = updated_at WHERE status IN ('APPROVED','REJECTED','CLOSED') AND reviewed_at IS NULL;` — JD seed và JD duyệt tạm bằng SQL trước đây chưa có `reviewed_at`. `reviewed_by` để NULL (không bịa người duyệt).

`companies` và `jobs` không đổi cột. `companies.status` vẫn là nguồn sự thật của trạng thái công ty; "khoá lúc nào, bởi ai, lý do" lấy từ dòng `LOCK` mới nhất của `company_actions`.

### identity-service — `V3__company_lock.sql`

`ALTER TABLE users ADD COLUMN company_locked_at TIMESTAMP WITH TIME ZONE;` — khác NULL nghĩa là HR đang bị **khoá theo công ty**. Tách khỏi `locked_at`/`locked_reason` của DN-05 (**khoá riêng**). `User.isLoginBlocked()` = khoá riêng hoặc khoá theo công ty.

### Sửa DB dev đã chạy số cũ `V5__job_review.sql`

Bản nháp đầu của nhánh này đặt migration là `V5__job_review.sql`; sau khi merge `test` (có `V5__drop_english_skill.sql`) đổi thành `V6`. Ai đã chạy company-service của nhánh này trước đó sẽ bị Flyway báo lệch phiên bản. Kiểm tra `SELECT version, script FROM company.flyway_schema_history;` — **chỉ khi** có dòng version `5` script `V5__job_review.sql`, tắt company-service rồi chạy:

```sql
DELETE FROM company.flyway_schema_history WHERE version = '5' AND script = 'V5__job_review.sql';
DROP TABLE IF EXISTS company.company_actions;
DROP INDEX IF EXISTS company.idx_jobs_status_deadline;
```

Khởi động lại company-service: Flyway chạy `V5__drop_english_skill` rồi `V6__job_review`.

## 3. API

Qua gateway `http://localhost:8080/api/v1` (route `company` thêm `/api/v1/staff/jobs/**`, `StripPrefix=2`; `/api/v1/jobs/**`, `/api/v1/staff/companies/**` đã có). Thành công trả thẳng DTO, lỗi là `{code, message, errors?}`. Đặc tả đầy đủ: [company-openapi.yaml](company-openapi.yaml).

| Endpoint | Vai trò | Thành công | Lỗi chính |
| --- | --- | --- | --- |
| `GET /public/jobs?q=&skillIds=&city=&level=&workMode=&type=&salaryFrom=&salaryTo=&companyId=&sort=&page=&size=` (UI-01) | công khai | 200 `PageResponse<PublicJobItem>` | 400 `BAD_REQUEST` (page/size, enum, sort) |
| `GET /public/jobs/{id}` (UI-01) | công khai | 200 `PublicJobDetail` | 404 `NOT_FOUND` (mọi trường hợp không hiện) |
| `GET /public/companies`, `GET /public/companies/{id}` (UI-01) | công khai | 200 `PublicCompanyItem[]` / `PublicCompanyDetail` | 404 (không có hoặc công ty bị khoá) |
| `GET /jobs/{id}` | `HR` | 200 `JobResponse` (chi tiết JD của công ty mình, DN-02) | 404 |
| `GET /staff/jobs?status=&q=&companyId=&page=&size=` (UI-01) | `STAFF` | 200 `PageResponse<StaffJobItem>` | 400 (gồm `status=DRAFT`) |
| `GET /staff/jobs/summary` (UI-01) | `STAFF` | 200 `{total, byStatus}` | — |
| `GET /staff/jobs/{id}` (UI-01) | `STAFF` | 200 `StaffJobDetail` | 404 (gồm JD nháp) |
| `POST /staff/jobs/{id}/approve` (UI-01 + lịch sử DN-07) | `STAFF` | 200 `StaffJobDetail`, `APPROVED` | 404 (id không có), 409 `INVALID_JOB_STATUS` (gồm JD nháp) / `JOB_EXPIRED` / `CONFLICT` |
| `POST /staff/jobs/{id}/reject` body `{reason}` (UI-01 + lịch sử DN-07) | `STAFF` | 200 `StaffJobDetail`, `REJECTED` | 400 `VALIDATION_ERROR` (`errors.reason`), 404 (id không có), 409 (gồm JD nháp) |
| `POST /staff/jobs/{id}/close` body `{reason}` (**DN-07**) | `STAFF` | 200 `StaffJobDetail`, `CLOSED` | 400, 404 (id không có), 409 (gồm JD nháp) |
| `POST /staff/companies/{id}/lock` body `{reason}` (**DN-07**) | `STAFF` | 200 `StaffCompanyDetail` (kèm `lock`) | 400, 404, 409 `CONFLICT`, 503 `EXTERNAL_UNAVAILABLE` |
| `POST /staff/companies/{id}/unlock` (**DN-07**) | `STAFF` | 200 `StaffCompanyDetail` (`lock` null) | 404, 409 `CONFLICT`, 503 |
| `GET /staff/companies/{id}/history?page=&size=` (**DN-07**) | `STAFF` | 200 `PageResponse<CompanyActionItem>` | 400, 404 |

Mọi endpoint cần token còn có 401 `UNAUTHORIZED`, 403 `FORBIDDEN` (sai vai trò), 403 `MUST_CHANGE_PASSWORD`. Id trên đường dẫn không phải UUID → 400 `BAD_REQUEST`.

**Quyền `STAFF` so với `ADMIN`:** cả `/staff/jobs/**` và `/staff/companies/**` của DN-05/DN-07 (danh sách, chi tiết công ty, khoá / mở khoá, lịch sử thao tác, thêm HR) đều **chỉ `STAFF`**: token ADMIN gọi bất kỳ đường nào trong hai nhóm này đều nhận 403 `FORBIDDEN` (kể cả các endpoint *đọc* của `/staff/jobs/**`). Ma trận quyền [NT-01](NT-01-authentication.md) đã bỏ "Duyệt JD" ở cột Quản trị. Trước đây `/staff/jobs/**` là `STAFF_OR_ADMIN` (nền UI-01) nhưng đã siết lại còn `STAFF` theo yêu cầu nghiệp vụ. Giao diện quản trị cũng không còn mục JD nên chênh lệch này không lộ ra trên web.

### 3.1 Quy tắc "ứng viên thấy JD nào"

Một JD hiện với ứng viên khi và chỉ khi `status = APPROVED` **và** `deadline >= hôm nay` theo `Asia/Ho_Chi_Minh` (bean `Clock`, `JobRules.today`) **và** công ty `ACTIVE`. Viết đúng một chỗ: `PublicJobSpecifications.visible(today)` (UI-01) — Criteria với subquery lấy các công ty đang `ACTIVE` — dùng cho `GET /public/jobs`, `GET /public/jobs/{id}` và phần đếm `openJobs` của `GET /public/companies`. JD có hạn nộp đúng hôm nay (giờ VN) vẫn hiện, hôm qua thì ẩn; JD **không ghi hạn nộp** (`deadline` null) cũng được coi là còn hiện (thực tế không gặp: JD phải có hạn nộp mới gửi duyệt được).

### 3.2 Trang việc làm công khai

- `CompanySecurityConfig` mở `permitAll` cho `GET /public/jobs`, `/public/jobs/*`, `/public/companies`, `/public/companies/*` (mẫu một đoạn), nên `/jobs/{id}/match/**` (DN-06) vẫn cần đăng nhập. Token thiếu hoặc sai vẫn 200; token hợp lệ vẫn đi qua bộ lọc chung (token `mustChangePassword` → 403, HR của công ty bị khoá → **401**, xem mục 5.3).
- `GET /public/jobs`: bộ lọc `q` (tiêu đề, vị trí, tên công ty), `skillIds`, `city` (khớp một phần), `level`, `workMode`, `type`, `salaryFrom`/`salaryTo` (khoảng lương giao nhau; JD không ghi lương bị loại khi có lọc), `companyId`; `sort=newest` (mặc định, `createdAt` giảm dần rồi `id`) hoặc `sort=salary`; `page` từ 1, `size` tối đa 100. Kỹ năng và công ty lấy bằng truy vấn gom cho cả trang (không N+1).
- `PublicJobItem`: `id, title, level, type, workMode, city, salaryMin, salaryMax, deadline, createdAt`, `skills [{skillId, required, minScore}]`, `company {id, name, logoUrl, industry, size, city}`.
- `PublicJobDetail`: các trường trên + `position, quantity, address, description, requirements, benefits`; `skills` sắp bắt buộc trước rồi `minScore` giảm dần (frontend ghép tên với `GET /skills`). Không có `status`, `rejectReason`, `reviewedBy`, `reviewedAt`, `createdBy`.
- `GET /public/jobs/{id}` với JD chờ duyệt, nháp, bị trả lại, đã đóng, quá hạn, của công ty bị khoá, hoặc id không tồn tại → cùng một 404 "Không tìm thấy tin tuyển dụng hoặc tin đã hết hạn.".
- `GET /public/companies` trả mảng (không phân trang) công ty `ACTIVE` kèm `openJobs`, nhiều tin trước rồi theo tên; `GET /public/companies/{id}` trả hồ sơ công khai, công ty không tồn tại hoặc `LOCKED` → 404 "Không tìm thấy công ty.".
- Chi tiết JD của **HR** là `GET /jobs/{id}` (DN-02, `@PreAuthorize(Roles.HR)`), không nằm trong nhóm công khai.

### 3.3 Cán bộ xử lý JD

- **Cán bộ không thấy JD nháp.** `GET /staff/jobs` chỉ liệt kê `PENDING`/`APPROVED`/`REJECTED`/`CLOSED`, `status=DRAFT` → 400 "Cán bộ không xem được JD nháp.", và `GET /staff/jobs/{id}` của một JD `DRAFT` → 404 `NOT_FOUND` "Không tìm thấy JD." (giống id không tồn tại).
- **Nhưng thao tác trên JD nháp là 409, không phải 404** (tiêu chí 5): `approve`/`reject`/`close` trên một JD `DRAFT` **đang tồn tại** → 409 `INVALID_JOB_STATUS` "JD vẫn là bản nháp, HR chưa gửi duyệt nên cán bộ không xử lý được.". 404 chỉ dành cho id không có trong DB. Hai cách đọc JD nằm cạnh nhau trong `StaffJobService`: `visibleJob` (phần xem, lọc bỏ `DRAFT` → 404) và `reviewableJob` (phần thao tác, `DRAFT` → 409). Lỗi ném trước khi đổi dữ liệu nên **không** ghi dòng `company_actions` nào.
- `GET /staff/jobs`: `status` tuỳ chọn (bỏ trống = mọi trạng thái trừ `DRAFT`, dùng cho tab "JD của công ty"), `q` tìm theo tiêu đề / vị trí / tên công ty, `companyId` tuỳ chọn. `status=PENDING` sắp `updated_at` **tăng dần** (gửi sớm nhất trước — JD đang `PENDING` không sửa được nên `updated_at` là lúc gửi); các trường hợp khác giảm dần. `StaffJobItem`: `id, title, level, status, deadline, submittedAt` (= `updatedAt`), `reviewedAt, requiredSkillCount, rejectReason` (chỉ khác null khi `REJECTED`), `companyId, companyName, companyStatus`.
- `GET /staff/jobs/summary` trả `{total, byStatus}` đủ 4 khoá (không tính `DRAFT`); màn Duyệt JD lấy số trên tab từ đây.
- `StaffJobDetail`: `{job: JobResponse, reviewedBy: UUID | null, company {id, name, status, industry, size, city, logoUrl}}`. Mọi trạng thái trừ `DRAFT`, mọi công ty; `company.status = LOCKED` là nguồn của nhãn "Công ty đang bị khoá" trên giao diện. `reviewedBy` chỉ là userId — tên cán bộ xem ở tab Lịch sử thao tác (`GET /staff/companies/{id}/history`).
- **Chi nhánh (DN-02):** `StaffJobDetail.job` có thêm `branchId`, `branchName` (chỉ thêm trường); `StaffJobItem` không đổi; duyệt và trả lại JD không kiểm tra lại chi nhánh.
- Mỗi thao tác chạy trong một transaction: kiểm tra trạng thái, đổi JD, ghi `reviewed_by = cán bộ`, `reviewed_at = bây giờ`, và **một** dòng `company_actions` (phần DN-07 thêm vào `StaffJobService` của UI-01). Lỗi trạng thái ném trước khi ghi nên không có dòng lịch sử. `saveAndFlush` để xung đột `@Version` (hai cán bộ cùng xử lý) lộ ra ngay → 409 `CONFLICT`.

| Thao tác | Từ | Sang | Lý do | Lịch sử | Lỗi riêng |
| --- | --- | --- | --- | --- | --- |
| `approve` | `PENDING` | `APPROVED`, xoá `rejectReason` | không | `APPROVE_JD` | hạn nộp trước hôm nay → 409 `JOB_EXPIRED` "Hạn nộp của JD đã qua. Hãy trả lại để HR cập nhật hạn nộp trước khi duyệt." |
| `reject` | `PENDING` | `REJECTED`, `rejectReason = lý do` | bắt buộc | `REJECT_JD` + lý do | |
| `close` | `APPROVED` | `CLOSED` (`rejectReason` không đổi) | bắt buộc | `CLOSE_JD` + lý do | `INVALID_JOB_STATUS` ghi "Chỉ đóng được JD đang đăng (đã duyệt)." |

Trạng thái khác (kể cả `DRAFT`) → 409 `INVALID_JOB_STATUS`. Lý do (`ReasonRules`, dùng chung cho `reject`, `close` và khoá công ty): bắt buộc, cắt khoảng trắng hai đầu, 1–1000 ký tự tính sau khi cắt; thiếu, rỗng hoặc chỉ có khoảng trắng — kể cả khoảng trắng không ngắt U+00A0, U+2007, U+202F — → 400 `VALIDATION_ERROR` `errors.reason` "Vui lòng nhập lý do"; dài hơn → "Lý do tối đa 1000 ký tự". JD của công ty bị khoá vẫn duyệt được; nó chỉ hiện ở trang việc làm khi công ty được mở khoá.

**Đóng JD ghi đè người duyệt.** `close` đi cùng đường `review(...)` với `approve`/`reject`, nên nó đặt `reviewed_by`/`reviewed_at` thành người đóng và thời điểm đóng; cán bộ đã duyệt JD trước đó chỉ còn trong `company_actions`. Lý do đóng cũng chỉ nằm trong lịch sử, `StaffJobDetail` không trả nó. Giao diện vì vậy ghi "Đã duyệt, JD đã đóng" kèm thời điểm đóng; muốn biết ai duyệt và vì sao JD bị đóng thì mở tab Lịch sử thao tác của công ty.

### 3.4 Mã lỗi mới (`CompanyErrorCode`)

| Mã | HTTP | Khi nào |
| --- | --- | --- |
| `JOB_EXPIRED` | 409 | cán bộ duyệt JD `PENDING` có hạn nộp trước hôm nay (giờ VN) |

`EXTERNAL_UNAVAILABLE` (503) của khoá / mở khoá công ty có message riêng "Không cập nhật được tài khoản HR, vui lòng thử lại.".

## 4. Vòng đời JD đầy đủ

```text
DRAFT ──HR submit──▶ PENDING ──cán bộ duyệt──▶ APPROVED ──HR close / cán bộ close (lý do)──▶ CLOSED
                       ▲   └──cán bộ trả lại (lý do)──▶ REJECTED                    ▲
                       │                                   │                         │
                       └────────── HR sửa rồi submit ──────┘                         │
APPROVED ──HR sửa (qua kiểm tra gửi duyệt)──▶ PENDING                                │
APPROVED có deadline < hôm nay ──job tự đóng 00:05 hằng ngày──────────────────────────┘
```

| Trạng thái | HR (DN-02) | Cán bộ (DN-07) | Ứng viên thấy |
| --- | --- | --- | --- |
| `DRAFT` | sửa, gửi duyệt | 409 với mọi thao tác | không |
| `PENDING` | chỉ xem | duyệt, trả lại | không |
| `APPROVED` | sửa (về `PENDING`), đóng | đóng (lý do) | có, nếu còn hạn và công ty `ACTIVE` |
| `REJECTED` | sửa, gửi duyệt lại (xoá lý do) | 409 | không |
| `CLOSED` | chỉ xem | 409 | không |

**Job tự đóng** (`JobAutoCloseScheduler`, `@Scheduled(cron = "0 5 0 * * *", zone = "Asia/Ho_Chi_Minh")`, bật `@EnableScheduling` ở `SchedulingConfig`): một câu `UPDATE` đóng mọi JD `APPROVED` có `deadline < JobRules.today(clock)`, tăng `version`, đặt `updated_at`; không đổi `reviewed_*`, không ghi `company_actions`; ghi log INFO số JD đã đóng; chạy lại nhiều lần không sai. Cờ `app.jobs.auto-close.enabled` (biến `JOB_AUTO_CLOSE_ENABLED`, mặc định `true`). Một instance, không khoá phân tán.

## 5. Khoá công ty

### 5.1 Luồng khoá / mở khoá (company-service)

```text
STAFF ──POST /staff/companies/{id}/lock {reason}──▶ company-service
  kiểm lý do (400) ─▶ transaction:
    SELECT … FOR UPDATE công ty (404; đã LOCKED → 409)
    companies.status = LOCKED, ghi company_actions LOCK + lý do (flush)
    lấy mọi user_id trong company_hr (kể cả HR đang bị khoá riêng), sắp theo id
    ──POST /internal/users/company-lock {userIds ≤ 100, locked: true}──▶ identity   (từng lô, TRƯỚC khi commit)
        lô k lỗi (tắt, timeout, 4xx, 5xx) → gọi bù locked=false cho mọi lô đã gửi (gồm lô k) → 503, rollback
    commit (commit lỗi sau khi identity đã nhận → afterCompletion gọi bù chiều ngược)
  trả StaffCompanyDetail (tra tên cán bộ sau khi commit)
```

- Công ty không có HR → không gọi identity.
- Mở khoá giống hệt, chiều ngược (`ACTIVE`, `UNLOCK` không lý do, `locked: false`); đang `ACTIVE` → 409 "Công ty không bị khoá".
- Đây là **ngoại lệ có chủ đích** so với quy ước "không gọi HTTP trong transaction" của DN-05: trạng thái công ty và cờ của HR phải đổi cùng nhau ([service-conventions.md](../architecture/service-conventions.md#6-cơ-sở-dữ-liệu-và-api-nội-bộ)). Gọi bù lỗi chỉ ghi log ERROR (cần sửa tay).
- Khoá dòng công ty làm hai lần khoá / mở khoá đồng thời chạy lần lượt (một bên 409). Ghi `company_hr` khi tạo HR (DN-01) lấy cùng khoá dòng và kiểm lại `LOCKED`, nên HR mới không lọt vào giữa; tạo HR cho công ty bị khoá → 403 `COMPANY_LOCKED`.
- `StaffCompanyDetail.lock = {lockedAt, reason, lockedBy {id, fullName}}` từ dòng `LOCK` mới nhất; null khi `ACTIVE`. `GET /staff/companies/{id}` trả cùng trường (cho banner).
- `StaffHrAccount.status` vẫn chỉ nói về **khoá riêng** (`LOCKED` khi và chỉ khi `lockedAt != null`), thêm `companyLocked`. company-service không chép thẳng `status` của identity nữa. Khoá / mở khoá riêng một HR vẫn làm được khi công ty đang khoá; HR đang bị khoá riêng vẫn bị khoá sau khi mở khoá công ty.

### 5.2 identity-service

`POST /internal/users/company-lock` (`InternalKeyFilter`, header `X-Internal-Key`) body `{userIds: [UUID] 1–100, locked: boolean}` → 200 mảng `InternalUserStatusResponse`. Chỉ áp dụng cho user role `HR`; id không tồn tại hoặc không phải HR bị bỏ qua; khoá lại HR đã khoá theo công ty giữ nguyên `company_locked_at` cũ. Thiếu / sai khoá → 401 `INVALID_SERVICE_KEY`; body sai → 400 `VALIDATION_ERROR`.

| Điểm | Khi HR bị khoá theo công ty |
| --- | --- |
| `POST /auth/login` | 403 `ACCOUNT_DISABLED` "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng", **chỉ khi mật khẩu đúng** (sai mật khẩu vẫn 401 `INVALID_CREDENTIALS`, chống dò email bị khoá). Khoá riêng (DN-05) cũng chỉ được báo sau khi mật khẩu đúng và giữ message "Tài khoản đã bị khoá"; HR vừa bị khoá riêng vừa bị khoá theo công ty nhận message của khoá riêng (kiểm `isAdminLocked()` trước) |
| `POST /auth/sso` | như trên |
| `IdentityJwtAuthenticationFilter` (mọi đường dẫn, kể cả `/auth/**`) | 401 `ACCOUNT_DISABLED` |
| Quên / đặt lại mật khẩu | quên mật khẩu vẫn 200 nhưng không cấp token, không gửi thư; đặt lại không mở khoá |
| `POST /internal/users/lookup` | `status = LOCKED` + field mới `companyLocked: true` |
| `unlock` riêng (DN-05) | không đụng `company_locked_at` |

### 5.3 Chặn token đang còn hạn

| Service | Cách chặn |
| --- | --- |
| identity-service | `IdentityJwtAuthenticationFilter` đọc `users` mỗi request (`isLoginBlocked()`) → 401 `ACCOUNT_DISABLED` |
| company-service | `HrLockedFilter`: một truy vấn join `company_hr`–`companies` (`findAccessState`); khoá riêng báo "Tài khoản đã bị khoá", công ty `LOCKED` báo "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng", cả hai 401 `ACCOUNT_DISABLED` |
| recruitment-service | không sửa: `HrLockedFilter` của nó hỏi `lookup`, `status = LOCKED` nên tự được bao |

Hệ quả có chủ đích: HR của công ty `LOCKED` mất **mọi** quyền ở company-service, kể cả đọc (`GET /companies/me`, `/companies/me/jobs`, `GET /jobs/{id}`...). Các nhánh 403 `COMPANY_LOCKED` của DN-01/DN-02 còn giữ làm lớp phòng thủ thứ hai.

Kể cả **endpoint công khai `/public/**` cũng trả 401** với token của HR thuộc công ty bị khoá: `HrLockedFilter` được gắn ngay sau `JwtAuthenticationFilter` nên nó chạy trước controller, không phân biệt đường `permitAll`. Chấp nhận có chủ đích — HR không dùng trang việc làm; khách và ứng viên không bị ảnh hưởng (token thiếu hoặc sai vẫn 200). Phía web, axios gặp 401 thì đưa về `/login`, nên phiên hr1 đang mở bị đẩy ra trang đăng nhập ở request kế tiếp (đúng tiêu chí 3).

### 5.4 Khi công ty bị khoá

- JD `APPROVED` biến khỏi `GET /public/jobs` và trang `/jobs`; `GET /public/jobs/{id}` → 404; công ty biến khỏi `GET /public/companies` và `GET /public/companies/{id}` → 404. JD giữ nguyên trạng thái, mở khoá là hiện lại.
- `application-context` trả `companyLocked = true` (UT-01 đã chặn ứng tuyển); `hrEmails` rỗng vì HR có `status = LOCKED` ở identity.
- Đơn ứng tuyển đã nộp không bị ảnh hưởng.

### 5.5 Lịch sử thao tác

`GET /staff/companies/{id}/history`: mới nhất trước (`created_at` giảm dần, rồi `id`), phân trang. `CompanyActionItem`: `id, action, createdAt, reason, staff {id, fullName}, job {id, title} | null`. Tên cán bộ tra theo lô ≤ 100 qua `lookup`; identity lỗi → vẫn 200 với `fullName = null` (giao diện hiện id rút gọn). Tiêu đề JD lấy bằng một truy vấn cho cả trang.

## 6. Cách chạy

Cần Docker (Postgres, MailHog), Java 21 + Maven, Node 24. Mỗi lệnh chạy từ gốc repo, mỗi tiến trình dài một terminal. Không có biến môi trường bắt buộc mới.

```bash
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000 (SSO staff1, candidate1)
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,api-gateway -am install -DskipTests
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8081, chạy V3__company_lock
mvn -f server/services/profile-service/pom.xml spring-boot:run                                     # :8082, danh mục kỹ năng
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"    # :8085, chạy V6__job_review, seed 16 JD
mvn -f server/api-gateway/pom.xml spring-boot:run                                                  # :8080
(cd web && npm ci && npm run dev -- --port 3000)                                                   # http://localhost:3000
```

Trang việc làm để nghiệm thu tiêu chí 1 và 3 là **`http://localhost:3000/jobs`** (và `/jobs/{jobId}`, `/companies`) của UI-01 — đọc `GET /public/jobs` qua gateway, **không cần biến môi trường nào**.

Trang `/candidate/jobs` (ứng viên đã đăng nhập) và `/jobs` (khách) của DN-04 cùng đọc `GET /public/jobs` qua gateway, không cần biến môi trường; xem [DN-04](DN-04-job-board.md).

Muốn thử ứng tuyển, chạy thêm recruitment-service và mock như [DN-02 mục 6](DN-02-jobs.md#6-cách-chạy) (mock với `JWT_SECRET` giống identity và `MOCK_CV_OWNER_ID` = id của candidate1; recruitment với `PROFILE_SERVICE_URL=http://localhost:9000`, `INTERNAL_SERVICE_KEY=dev-internal-key`). Chạy web ở cổng khác 3000 thì đặt `WEB_BASE_URL=http://localhost:<cổng>` cho gateway (CORS) và mock (CORS của danh sách CV mẫu).

Biến cấu hình: `JOB_AUTO_CLOSE_ENABLED` (`app.jobs.auto-close.enabled`, mặc định `true`) tắt job tự đóng JD quá hạn. Lưu ý Maven trên PowerShell (đặt `-D...` trong nháy, không dùng `-am spring-boot:run`) xem [DN-01](DN-01-company-hr.md#5-cách-chạy). Đã chạy nhánh này với số migration cũ `V5__job_review.sql`: sửa DB dev theo [mục 2](#sửa-db-dev-đã-chạy-số-cũ-v5__job_reviewsql).

Đặt lại JD mẫu trên DB dev (chỉ xoá dữ liệu JD và lịch sử, không đụng bảng khác), rồi khởi động lại company-service với profile `dev`:

```sql
DELETE FROM company.match_scores;
DELETE FROM company.company_actions;
DELETE FROM company.job_skills;
DELETE FROM company.jobs;
```

Test backend: `mvn -f server/pom.xml -B clean test` (company-service, identity dùng H2 `MODE=PostgreSQL` + Flyway; identity được giả lập bằng mock bean / `MockRestServiceServer`). Test recruitment-service cần Testcontainers hoặc DB kiểm thử riêng qua `UT01_TEST_DB_URL` ([UT-02](UT-02-application-pipeline.md)), và `InterviewLiveFlowTest` chạy `node mock/server.js` nên cần `npm ci` trong `mock/` trước. Frontend: `npm run type-check`, `npm run lint`, `npm run build` trong `web/`.

Đi các kịch bản bằng [DN-07.http](DN-07.http) và giao diện `/staff/jobs`, `/staff/companies/{id}`.

## 7. Dữ liệu mẫu

Chỉ có khi chạy company-service với profile `dev` (`DEV_DATA_ENABLED=true`), chạy lại không trùng, UUID cố định `00000000-0000-0000-0003-000000000001` đến `…0016`. Hạn nộp tính theo `Clock` (hôm nay + 45 ngày). Seeder đặt `reviewed_at` cho mọi JD seed ở trạng thái đã xử lý (`APPROVED`/`REJECTED`/`CLOSED`), không seed `company_actions`. JD10–JD16 và công ty C (`LOCKED`) do DN-04 thêm.

| id (đuôi) | Công ty | Tiêu đề | Trạng thái | Ghi chú |
| --- | --- | --- | --- | --- |
| `…0001` | A | Junior Backend Developer (Java/Spring Boot) | `REJECTED` | lý do trả lại mẫu |
| `…0002` | A | Fresher ReactJS | `PENDING` | dùng cho kịch bản trả lại → HR sửa → duyệt |
| `…0003` | A | Thực tập sinh Tester | `APPROVED` | hiện ở trang việc làm |
| `…0004` | A | Middle Java Developer | `DRAFT` | cán bộ không thấy trong danh sách; xem chi tiết → 404, duyệt / trả lại / đóng → 409 (tiêu chí 5) |
| `…0005` | A | Senior DevOps | `CLOSED` | hạn nộp đã qua |
| `…0006`, `…0007` | A | Backend Developer Java / Fresher Java (mẫu DN-06) | `APPROVED` | hiện ở trang việc làm |
| `…0008` | B | Thực tập sinh Marketing | `APPROVED` | INTERNSHIP; bắt buộc `COMMUNICATION` 40; còn hiện khi khoá Công ty A |
| `…0009` | B | Nhân viên vận hành sàn TMĐT | `PENDING` | bắt buộc `COMMUNICATION` 40; hàng chờ có JD của hai công ty |

JD mẫu của Công ty A đã gắn chi nhánh theo [DN-01 mục 6](DN-01-company-hr.md#6-dữ-liệu-mẫu); duyệt JD không kiểm tra lại chi nhánh (kể cả JD nháp gắn chi nhánh đã ngừng hoạt động). Chi tiết JD nào gắn chi nhánh nào ở [DN-02 mục 7](DN-02-jobs.md#7-dữ-liệu-mẫu).

Sau khi seed: trang việc làm `/jobs` có **9** JD (`…0003`, `…0006`, `…0007`, `…0008`, `…0012` đến `…0016`), hàng chờ "Chờ duyệt" có **2** JD (`…0002`, `…0009`), `GET /staff/jobs?companyId=<A>` (mọi trạng thái, bỏ nháp) có **9** JD và `jdCount` của Công ty A ở `GET /staff/companies` là **9**; JD `…0010` (hết hạn) và `…0011` (công ty C bị khoá) không hiện ở `/jobs`. Tài khoản: `staff1` (SSO `lms-st-001`), `hr1@rikkeijobs.test` và `hr-new@rikkeijobs.test` (Công ty A, id `…0000a1`), `hr2@rikkeijobs.test` (Công ty B, id `…0000b2`), mật khẩu `Test@123`; `candidate1` SSO `lms-sv-001`.

## 8. Ca kiểm thử

| # | Ca | Cách thử | Kết quả mong đợi | Test tự động |
| --- | --- | --- | --- | --- |
| 1 | Trang việc làm (tiêu chí 1) | `DN-07.http` 2a–2c | chỉ JD `APPROVED`, còn hạn, công ty `ACTIVE`; hạn đúng hôm nay giờ VN còn, hôm qua ẩn; không token / token sai → 200; `size=101` → 400 | `PublicJobApiTest` (UI-01) |
| 2 | Chi tiết công khai | 2d, 2e | JD hiện → 200 không có `status`/`rejectReason`; mọi trường hợp không hiện → cùng 404; `/jobs/{id}/match/**` vẫn cần token | `PublicJobApiTest` (UI-01), `CompanyAuthorizationTest` |
| 3 | Duyệt (tiêu chí 1, 4) | 4f, 4h | 200 `APPROVED`, `reviewedBy/At`, dòng `APPROVE_JD`; JD có ở `GET /public/jobs` | `StaffJobReviewApiTest` |
| 4 | Duyệt sai trạng thái (tiêu chí 5) | 4e, 4g | `DRAFT`/`REJECTED`/`APPROVED`/`CLOSED` → 409 `INVALID_JOB_STATUS` (JD nháp: cả `approve`, `reject`, `close`), id không có → 404; `PENDING` quá hạn → 409 `JOB_EXPIRED`; không ghi lịch sử | `StaffJobReviewApiTest` |
| 5 | Trả lại (tiêu chí 2) | 4a–4d | thiếu / chỉ khoảng trắng / > 1000 → 400 `errors.reason`; hợp lệ → `REJECTED`; HR thấy lý do ở `GET /jobs/{id}`, sửa, `submit` → `PENDING` | `StaffJobReviewApiTest`, `JobLifecycleApiTest` |
| 6 | Đóng JD | 5a, 5b | `APPROVED` + lý do → `CLOSED`, dòng `CLOSE_JD`; trạng thái khác → 409 | `StaffJobReviewApiTest.closeApprovedOnly` |
| 7 | Khoá / mở khoá (tiêu chí 3) | 6b, 6d–6h, 7a–7d | `LOCKED`, dòng `LOCK`, identity nhận đúng HR (lô ≤ 100) `locked: true`; JD của A biến mất khỏi `/public/jobs`, JD của B còn; HR của A → 401 ở company-service (kể cả `/public/**`) và identity, đăng nhập 403; mở khoá → hiện lại, đăng nhập được | `StaffCompanyLockApiTest`, `HrLockedFilterTest` |
| 8 | Khoá sai | 6a, 6c, 7b | khoá khi đã khoá / mở khi đang hoạt động → 409; thiếu lý do → 400; identity lỗi → 503, công ty không đổi, không có lịch sử; lô lỗi giữa chừng được gọi bù; không có HR → không gọi identity | `StaffCompanyLockApiTest` (`lockTwiceOrUnlockActiveIs409`, `blankLockReasonRejected`, `identityDownLeavesCompanyUntouched`, `partialBatchFailureCompensates`, `timedOutBatchIsCompensated`, `lockCompanyWithoutHrSkipsIdentity`) |
| 9 | Lịch sử (tiêu chí 4) | 6i | mới nhất trước, có `staff.fullName`, `job.title`, `reason`; identity lỗi → 200, `fullName` null; phân trang | `CompanyHistoryApiTest` |
| 10 | Vai trò | 3e, 3f | token HR/CANDIDATE/**ADMIN** gọi `/staff/jobs/**` (kể cả các endpoint đọc) → 403; token HR/CANDIDATE/ADMIN gọi lock/unlock/history/chi tiết công ty → 403 | `StaffJobReviewApiTest`, `StaffCompanyLockApiTest`, `CompanyHistoryApiTest`, `CompanyAuthorizationTest` |
| 11 | Khoá đồng thời, commit lỗi | — | hai lần khoá cùng lúc → một 200, một 409, một dòng `LOCK`; commit lỗi sau khi identity đã nhận → gọi bù | `StaffCompanyLockApiTest` (`concurrentLockSerialized`, `rollbackAfterIdentityCompensates`) |
| 12 | Duyệt JD của công ty bị khoá | — | `APPROVED` nhưng không có ở `GET /public/jobs` tới khi mở khoá | `StaffCompanyLockApiTest.approvedJobOfLockedCompanyStaysHiddenUntilUnlock` |
| 13 | Job tự đóng | — | `APPROVED` hạn hôm qua → `CLOSED`; hạn hôm nay giữ; `PENDING` quá hạn giữ; chạy hai lần không lỗi | `JobAutoCloseSchedulerTest` |
| 14 | identity `company-lock` | 8a, 8b, 6j | thiếu khoá → 401; khoá → đăng nhập 403, token cũ 401, quên mật khẩu bị chặn, `lookup` `LOCKED` + `companyLocked`; mở khoá → đăng nhập lại được; khoá riêng còn sau khi mở khoá công ty; mở khoá riêng không xoá cờ công ty; id không phải HR bị bỏ qua | `InternalUserCompanyLockApiTest` |
| 15 | `StaffHrAccount` | `GET /staff/companies/{id}` khi khoá | `companyLocked = true`, `status` vẫn theo khoá riêng | `StaffCompanyLockApiTest.staffHrAccountShowsCompanyLock`, `individuallyLockedHrStaysLockedAfterCompanyUnlock` |
| 16 | Chi tiết JD của HR | 4c | `GET /jobs/{id}` giữ hành vi DN-02 (404 công ty khác, chỉ HR, 401 khi công ty bị khoá) | `JobApiTest`, `JobLifecycleApiTest` |
| 17 | Gateway | mọi request `{{gw}}/staff/jobs/...`, `{{gw}}/public/...` | `/api/v1/staff/jobs/**`, `/api/v1/public/**` tới company-service | `CompanyRouteIntegrationTest` |
| 18 | Seeder, migration | khởi động profile `dev` hai lần | thêm `…0008`, `…0009`, đặt `reviewed_at`, không trùng; `company_actions` ghi / đọc đúng | `DevDataSeederTest`, `CompanyActionPersistenceTest`, `HttpIdentityClientCompanyLockTest` |

Tên lớp test là các lớp trong `server/services/company-service/src/test`, `server/services/identity-service/src/test` và `server/api-gateway/src/test`. Chưa có test riêng cho xung đột `@Version` khi hai cán bộ cùng duyệt một JD (code dùng `saveAndFlush` để handler `CONFLICT` sẵn có bắt).

## 9. Kết quả xác minh

Đã chạy trên nhánh `feature/DN-07-job-review` (HEAD `39b08e1` cộng commit tài liệu này), ngày 27/11/2026, sau khi lấy UI-01 làm nền.

### 9.1 Test tự động

- `mvn -f server/pom.xml clean test` với `UT01_TEST_DB_URL=jdbc:postgresql://localhost:5432/rikkei_jobs_test` (DB kiểm thử riêng, **không** phải DB dev `rikkei_jobs`), `UT01_TEST_DB_USER/_PASSWORD=postgres`, `"-Dspring.datasource.hikari.maximum-pool-size=2"`: **BUILD SUCCESS, 12 module, 960 test, 0 lỗi, 1 test có sẵn bị skip** (common-core 14, api-gateway 27, identity-service 278, profile-service 174 (1 skip), company-service 270, internship/assessment/learning mỗi service 5, recruitment-service 177, ai-service 5).
- `web/`: `npm run type-check` thành công; `npm run lint` 0 lỗi, 1 cảnh báo có sẵn `import/no-anonymous-default-export` ở `commitlint.config.mjs`; `npm run build` thành công (có `/jobs`, `/jobs/[jobId]`, `/companies`, `/staff/jobs`, `/staff/jobs/[id]`, `/staff/companies/[id]`).
- `postman spec lint docs/api/company-openapi.yaml --issueType=syntax`: "No issues found"; parse bằng `js-yaml` được 32 path, 41 schema, mọi `$ref` đều có schema và không còn schema thừa.

### 9.2 Chạy tay toàn luồng trên giao diện mới

Postgres và MailHog trong Docker; mock (9000); identity và company-service chạy profile `dev`; profile-service; gateway; web dev ở cổng 3000. Dữ liệu là seed `dev` (Công ty A "RikkeiSoft", Công ty B "FPT Software") đã qua lần chạy tay trước. Trình duyệt điều khiển bằng Playwright (Edge), chụp ảnh từng bước.

| # | Bước | Kết quả |
| --- | --- | --- |
| 1 | Trang việc làm `/jobs` (khách, không token) trước khi duyệt | 4 tin; `GET /public/jobs` → 200 `total` 4; `GET /public/jobs/{JD1}` (đang `REJECTED`) → 404 "Không tìm thấy tin tuyển dụng hoặc tin đã hết hạn." |
| 2 | hr1 mở `/hr/jobs` và `/hr/jobs/{JD1}` | thấy "Lý do trả lại: Mức lương chưa rõ đơn vị, phần quyền lợi còn sơ sài." ở cả bảng và trang chi tiết; menu "Thao tác" → "Gửi duyệt" → "Đã gửi duyệt", JD thành `PENDING`; `GET /public/jobs/{JD1}` vẫn 404 (tiêu chí 1) |
| 3 | staff1 mở `/staff/jobs?status=PENDING` | hàng chờ 2 JD của hai công ty, JD gửi sớm nhất ở trên; mở `/staff/jobs/{JD1}` → "Trả lại cho doanh nghiệp": để trống lý do thì nút "Trả lại JD" bị **vô hiệu** và nhãn có dấu `*` bắt buộc; nhập lý do → "Đã trả lại", JD thành `REJECTED` (tiêu chí 2) |
| 4 | hr1 mở lại `/hr/jobs/{JD1}` | thấy đúng lý do vừa nhập; "Gửi duyệt" lần hai → `PENDING` |
| 5 | staff1 "Duyệt JD" → "Xác nhận duyệt" | "Đã duyệt, đang hiển thị"; trang `/jobs` lên **5** tin, có JD vừa duyệt; `GET /public/jobs` → `total` 5 (tiêu chí 1) |
| 6 | staff1 "Đóng JD" một JD đang tuyển, nhập lý do | "Đã duyệt, JD đã đóng"; `/jobs` còn **4** tin |
| 7 | staff1 "Khoá công ty" ở `/staff/companies/{A}`, nhập lý do | banner "Công ty đang bị khoá từ 27/11/2026 22:47 bởi Hoàng Thu Hà. Lý do: … HR không đăng nhập được; JD đang tuyển bị ẩn khỏi trang việc làm."; cả 3 HR có nhãn "Khoá theo công ty"; `/jobs` còn **1** tin (chỉ JD của Công ty B); `GET /public/companies/{A}` → 404 (tiêu chí 3) |
| 8 | hr1 đăng nhập lại | bị từ chối ngay tại `/login`: "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng" (403) |
| 9 | Phiên hr1 đang mở (token còn hạn) khi công ty bị khoá | `GET /companies/me` → 401 `ACCOUNT_DISABLED`; `GET /public/jobs` **cũng** 401 `ACCOUNT_DISABLED` (mục 5.3); identity `GET /auth/me` → 401; giao diện tự đưa về `/login` |
| 10 | Tab "Lịch sử thao tác" | mới nhất trước, đủ thời điểm / cán bộ "Hoàng Thu Hà" / hành động / tiêu đề JD / lý do: Khoá công ty (lý do), Đóng JD "Backend Developer Java", Duyệt JD "Junior Backend Developer" (không lý do), Trả lại JD (lý do) (tiêu chí 4). Tab "JD của công ty" hiện 6 JD của A (bỏ JD nháp) kèm nhãn trạng thái |
| 11 | "Mở khoá" công ty A | `ACTIVE`, `/jobs` trở lại **4** tin, hr1 đăng nhập được vào `/hr` (tiêu chí 3) |
| 12 | Gọi API bằng token staff1 | duyệt JD `DRAFT` → **404** `NOT_FOUND` lúc chạy tay 27/11 (hành vi của UI-01); từ bản sửa 409 của tiêu chí 5 thì ca này trả **409** `INVALID_JOB_STATUS` — xem test `draftsAreHiddenAndOnlyStaffAllowed`; trả lại với lý do `"   "` → 400 `VALIDATION_ERROR`, `errors.reason` = "Vui lòng nhập lý do"; đóng JD đang `PENDING` → 409 `INVALID_JOB_STATUS` "Chỉ đóng được JD đang đăng (đã duyệt)." |

### 9.3 Chưa kiểm tay

- Job tự đóng JD quá hạn lúc 00:05 (có `JobAutoCloseSchedulerTest`).
- identity tắt khi khoá (503 + gọi bù), khoá đồng thời, commit lỗi sau khi identity đã nhận (có test ở mục 8).
- `JOB_EXPIRED` trên giao diện: seed không có JD `PENDING` nào đã quá hạn, nên chỉ có test tự động (`StaffJobReviewApiTest`) và nút "Duyệt JD" bị vô hiệu khi JD quá hạn.
- Ứng tuyển từ trang việc làm (recruitment-service không chạy trong lần này; đã kiểm ở lần chạy trước, DN-07 không đổi phần đó).
- `DN-07.http` mới được đối chiếu qua các lệnh gọi ở trên, chưa chạy lần lượt cả file.

### 9.4 Ảnh minh chứng

Ảnh chụp trong lần chạy tay ở mục 9.2 (27/11/2026, giao diện UI-01, trình duyệt Edge qua Playwright). Công ty A trên DB dev tên **"RikkeiSoft"**, Công ty B tên **"FPT Software"**; cán bộ là staff1 "Hoàng Thu Hà", HR là hr1 "HR Công ty A" (`hr1@rikkeijobs.test`). Cột "Tiêu chí" là số thứ tự trong danh sách tiêu chí nghiệm thu ở [mục 1](#1-mục-tiêu); `—` là bước không nằm trong danh sách đó.

| Tiêu chí | Ảnh | Nội dung |
| --- | --- | --- |
| 1 | ![Trang việc làm trước khi duyệt](screenshots/DN-07/trang-viec-lam-truoc-khi-duyet.png) | Trang việc làm công khai `/jobs` mở bằng khách (không token): **4 việc làm**, không có "Junior Backend Developer (Java/Spring Boot)" vì JD này đang `REJECTED`/`PENDING`. `GET /public/jobs` trả `total` 4, `GET /public/jobs/{JD1}` trả 404 |
| 1 | ![Hàng chờ duyệt JD](screenshots/DN-07/staff-hang-cho-duyet-jd.png) | Màn "Duyệt JD" của cán bộ (`/staff/jobs`): 5 thẻ số liệu lấy từ `GET /staff/jobs/summary` (Chờ duyệt 2, Đang tuyển 4, Bị trả lại 0, Đã đóng 2, Tất cả 8 — "Trừ bản nháp"), tab "Chờ duyệt" đang chọn. Hàng chờ gồm 2 JD của **hai công ty khác nhau**, ghi chú "Xếp theo thời gian gửi, JD gửi sớm nhất ở trên cùng", mỗi dòng có cấp bậc, hạn nộp còn lại, thời điểm gửi và số kỹ năng bắt buộc |
| 2 | ![Trả lại khi chưa nhập lý do](screenshots/DN-07/staff-tra-lai-thieu-ly-do.png) | Trang xử lý một JD chờ duyệt. Khối "Quyết định duyệt" có danh sách tự kiểm tra (mô tả ≥ 50 ký tự, có kỹ năng bắt buộc, hạn nộp còn ≥ 7 ngày, có mức lương, công ty đang hoạt động), ô "Lý do trả lại \*" đang **trống** (`0/1000`) nên nút "Trả lại JD" **bị vô hiệu** — giao diện chặn trước khi gọi API; gọi thẳng API với lý do `"   "` thì backend trả 400 `VALIDATION_ERROR`, `errors.reason` = "Vui lòng nhập lý do". Ảnh cũng cho thấy 5 lý do mẫu bấm nhanh |
| 2 | ![Đã trả lại JD](screenshots/DN-07/staff-da-tra-lai-jd.png) | Sau khi nhập lý do và bấm "Trả lại JD": khối "Kết quả duyệt" đổi thành "**Đã trả lại** 22:45 27/11/26" kèm nguyên văn lý do, và nút "Mở JD chờ duyệt tiếp theo" để cán bộ xử lý liên tục |
| 2 | ![HR thấy lý do trả lại](screenshots/DN-07/hr-thay-ly-do-tra-lai.png) | hr1 mở JD ở `/hr/jobs/{id}`: nhãn "Bị trả lại" cạnh tiêu đề và dải đỏ "Lý do trả lại: Mô tả công việc còn sơ sài: bổ sung phần quyền lợi và ghi rõ mức lương theo tháng." ngay đầu form, HR sửa được bình thường (tiêu chí 2 — HR thấy lý do) |
| 2 | ![HR gửi duyệt lại](screenshots/DN-07/hr-gui-duyet-lai.png) | hr1 sửa xong và bấm "Gửi duyệt": thông báo xanh "Đã gửi duyệt", JD quay về trạng thái "Chờ duyệt" ở bảng `/hr/jobs`, thẻ đếm "Bị trả lại" về **0** và "Chờ duyệt" lên **1** (tiêu chí 2 — gửi lại được) |
| 1 | ![Cán bộ đã duyệt JD](screenshots/DN-07/staff-da-duyet-jd.png) | Cán bộ bấm "Duyệt JD" → xác nhận: "Kết quả duyệt" thành "**Đã duyệt, đang hiển thị** 22:46 27/11/26", nhãn JD đổi sang "Đang tuyển", và hiện nút "Đóng JD" (của DN-07) kèm giải thích CLOSED là trạng thái cuối, HR không sửa hay gửi duyệt lại được |
| 1 | ![Trang việc làm sau khi duyệt](screenshots/DN-07/trang-viec-lam-sau-khi-duyet.png) | Vẫn trang `/jobs` của khách: **5 việc làm**, "Junior Backend Developer (Java/Spring Boot)" đã xuất hiện ngay sau khi duyệt — đúng tiêu chí 1 (chờ duyệt thì không hiện, duyệt xong thì hiện) |
| — | ![Cán bộ đã đóng JD](screenshots/DN-07/staff-da-dong-jd.png) | Đóng một JD đang tuyển ("Backend Developer Java (mẫu DN-06)") kèm lý do bắt buộc: nhãn đổi sang "Đã đóng", "Kết quả duyệt" ghi "**Đã duyệt, JD đã đóng** 22:46 27/11/26". Lý do đóng chỉ nằm trong tab Lịch sử thao tác (xem ảnh cuối), `StaffJobDetail` không trả nó |
| —, 3 | ![Trang việc làm sau khi đóng JD và sau khi mở khoá](screenshots/DN-07/trang-viec-lam-sau-khi-dong-jd-va-mo-khoa.png) | Trang `/jobs` còn **4 việc làm**: JD vừa đóng đã biến mất, JD vừa duyệt vẫn còn. Đây **cũng** là ảnh của bước mở khoá (mục 9.2 bước 11) vì hai thời điểm cho ra cùng một danh sách 4 tin — JD của Công ty A trở lại đầy đủ sau khi mở khoá |
| 3 | ![Banner công ty bị khoá](screenshots/DN-07/staff-banner-cong-ty-bi-khoa.png) | `/staff/companies/{A}` sau khi khoá: nhãn "Đã khoá", nút đổi thành "Mở khoá công ty", dải đỏ "Công ty đang bị khoá từ 27/11/2026 22:47 bởi Hoàng Thu Hà. Lý do: Đăng tin tuyển dụng sai sự thật nhiều lần, tạm khoá chờ xác minh lại giấy phép. HR không đăng nhập được; JD đang tuyển bị ẩn khỏi trang việc làm."; cả **3 tài khoản HR** mang nhãn "Khoá theo công ty" (cờ `companyLocked` lấy từ identity) |
| 3 | ![Trang việc làm sau khi khoá công ty](screenshots/DN-07/trang-viec-lam-sau-khi-khoa-cong-ty.png) | Trang `/jobs` của khách còn **1 việc làm** — chỉ JD của Công ty B (FPT Software); toàn bộ JD đang tuyển của Công ty A biến mất mà không đổi trạng thái JD (tiêu chí 3) |
| 3 | ![hr1 không đăng nhập được](screenshots/DN-07/hr-dang-nhap-bi-tu-choi.png) | hr1 nhập đúng email và mật khẩu ở tab "Doanh nghiệp" của `/login`: bị từ chối với "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng" (403 `ACCOUNT_DISABLED` từ identity), ở lại trang đăng nhập (tiêu chí 3) |
| 3 | ![Phiên hr1 đang mở bị đẩy về /login](screenshots/DN-07/hr-phien-dang-mo-bi-day-ve-login.png) | Phiên hr1 **mở từ trước** khi khoá, token vẫn còn hạn: request kế tiếp nhận 401 `ACCOUNT_DISABLED` (`GET /companies/me`, `GET /auth/me`, và cả `GET /public/jobs` — mục 5.3) nên `api.ts` tự đưa về `/login`. Token còn hạn không dùng được nữa |
| 3 | ![hr1 đăng nhập lại được sau khi mở khoá](screenshots/DN-07/hr-dang-nhap-lai-duoc.png) | Sau khi cán bộ bấm "Mở khoá": hr1 đăng nhập bình thường và vào `/hr` ("Xin chào, HR Công ty A", 3 tin đang tuyển). Mở khoá trả mọi thứ về nguyên trạng (tiêu chí 3) |
| 4 | ![Tab Lịch sử thao tác](screenshots/DN-07/staff-lich-su-thao-tac.png) | Tab "Lịch sử thao tác" của Công ty A, mới nhất trước, 12 thao tác: mỗi dòng có **thời điểm**, **cán bộ** ("Hoàng Thu Hà"), **hành động** (Mở khoá / Khoá công ty / Đóng JD / Duyệt JD / Trả lại JD), **tiêu đề JD** (`—` với thao tác cấp công ty) và **lý do** (`—` khi thao tác không cần lý do, ví dụ Duyệt JD và Mở khoá). Đây là chỗ duy nhất xem được lý do đóng JD và ai đã duyệt trước khi JD bị đóng (tiêu chí 4) |

Không chụp lại (có test tự động thay thế, xem [mục 8](#8-ca-kiểm-thử)):

- **Tiêu chí 5 — JD nháp.** Thao tác qua API, không có màn hình: `approve`/`reject`/`close` một JD `DRAFT` → 409 `INVALID_JOB_STATUS`, `GET /staff/jobs/{id}` của JD đó → 404, không ghi `company_actions` (`StaffJobReviewApiTest.draftsAreHiddenAndOnlyStaffAllowed`).
- **Hộp "Khoá công ty"** (nhập lý do) và **hộp "Đóng JD"**: chỉ chụp kết quả sau khi xác nhận; ràng buộc lý do có `StaffCompanyLockApiTest.blankLockReasonRejected` và `StaffJobReviewApiTest.blankReasonRejected`.
- **Tab "JD của công ty"**: đã kiểm ở bước 10 của mục 9.2 (6 JD của Công ty A, bỏ JD nháp); test `listHidesDraftsAndFiltersByStatus`.
- **`JOB_EXPIRED`, job tự đóng 00:05, identity tắt khi khoá, khoá đồng thời**: xem [mục 9.3](#93-chưa-kiểm-tay).
