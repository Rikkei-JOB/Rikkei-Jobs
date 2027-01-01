# Thiết kế: Ảnh giới thiệu cho JD và công ty (Cloudinary)

_Ngày: 2027-01-01 · Phạm vi: company-service + web · Đã đối chiếu code trên nhánh `test` ngày 2027-01-01 · Đã cập nhật sau khảo sát code_

## 1. Mục đích & lý do

HR muốn JD và trang công ty sinh động hơn bằng **ảnh minh hoạ/giới thiệu** (văn phòng,
đội ngũ, văn hoá, sản phẩm…). Hiện JD và công ty chỉ có chữ (CKEditor) và logo công ty;
không có chỗ nào cho ảnh giới thiệu.

Cần hai khả năng song song, dùng chung hạ tầng:

- **DN-01 — Sửa thông tin công ty:** thêm nhiều **ảnh mô tả công ty** ở trang "Sửa thông tin
  công ty", hiển thị ở trang công ty công khai.
- **DN-02 — Tạo JD:** thêm nhiều **ảnh của JD** ở form tạo/sửa JD (cạnh ô Mô tả), hiển thị cho ứng viên.

CKEditor **giữ nguyên** cho phần chữ — ảnh là trường riêng, không nhúng vào HTML mô tả.

## 2. Goals / Non-goals / Anti-goals

**Goals**
- Mỗi JD và mỗi công ty lưu được một **danh sách URL ảnh** (nhiều ảnh), sắp thứ tự được.
- Ảnh host trên **Cloudinary** (tài khoản của nhóm đã có); backend chỉ lưu URL, không giữ tệp.
- Upload theo kiểu **signed** (backend ký, giữ API secret ở server).
- Hiển thị: trang JD công khai, **thẻ JD ở trang việc làm** (ảnh đầu làm ảnh đại diện),
  trang công ty công khai, và khung "Xem trước như ứng viên" của HR.

**Non-goals**
- Không nhúng ảnh vào HTML của CKEditor (không đụng bộ lọc HTML, trần 50.000 ký tự, sanitizer).
- Không chuyển logo công ty hiện tại sang Cloudinary — logo giữ nguyên cơ chế file-system.
- Không làm thư viện media dùng lại cho thực thể khác ngoài JD + công ty (giữ gọn phạm vi;
  endpoint ký thì viết tổng quát được nhưng chỉ dùng cho 2 chỗ này).
- Không cắt/chỉnh ảnh, không đặt caption cho từng ảnh (có thể làm sau).

**Anti-goals (coi là thất bại dù chạy được)**
- Lộ Cloudinary **API secret** ra frontend (`NEXT_PUBLIC_*`) hoặc log.
- Lưu **URL tuỳ ý** vào DB (phải chỉ nhận URL thuộc đúng Cloudinary cloud của nhóm — vì URL
  sẽ render `<img>` ở trang công khai).
- Làm hỏng luồng lưu JD/công ty hiện tại, hoặc bắt HR phải có ảnh mới lưu được.

## 3. Ràng buộc

- Theo `service-conventions.md`: controller map `/<khu>/**`, thành công trả thẳng DTO,
  lỗi qua `GlobalExceptionHandler`, phân quyền `@PreAuthorize(Roles.HR)` + kiểm sở hữu ở service.
- `Job` và `Company` đều ở **company-service**, đều `ddl-auto: validate` → **mọi đổi schema phải có
  migration Flyway** (company-service đã có Flyway). Migration kế tiếp: **V17**, **V18**
  (đối chiếu `test` 2027-01-01: mới nhất là `V16__job_views_report_date.sql`).
- Dịch vụ ngoài lấy cấu hình từ env (không gõ cứng). Cloudinary là **dịch vụ ngoài thật, mới**,
  **không** nằm trong `docs/mock-contract.md` (file đó chỉ quản hệ thống mock) → không sửa file đó.
- Tài liệu, comment, message lỗi bằng tiếng Việt.
- Mã task: **DN-01** (sửa thông tin công ty + ảnh công ty) và **DN-02** (tạo JD + ảnh JD) — do chủ
  repo phụ trách.

## 4. Các hướng đã cân nhắc

| Hướng | Ý tưởng | Vì sao loại / chọn |
|------|---------|--------------------|
| A. Nhúng ảnh vào CKEditor (base64) | Chèn ảnh thẳng vào HTML mô tả | **Loại.** Đụng trần 50.000 ký tự (`RichTextRules.MAX_RAW_LENGTH`), phải nới allowlist của `HtmlSanitizer` (dùng chung mọi service) và DOMPurify → rủi ro XSS; base64 phình DB. Ngược với yêu cầu "ô ảnh riêng". |
| B. Ô ảnh riêng, tự lưu tệp (tái dùng `LogoStorage`/file-system) | Upload tạm lên server, phục vụ lại qua endpoint | **Loại.** Phải tự phục vụ ảnh, dọn ảnh mồ côi, lo dung lượng ổ đĩa. Cloudinary giải quyết hết. |
| C. **Ô ảnh riêng, URL Cloudinary (signed)** | Trình duyệt upload thẳng lên Cloudinary (ký bởi backend), DB lưu mảng URL | **Chọn.** Backend gọn (chỉ lưu URL + ký), CDN/biến đổi ảnh lo bởi Cloudinary, không ảnh mồ côi phía ta. Nhóm đã có tài khoản Cloudinary. |

Quyết định kèm theo (đã chốt với chủ repo):
- **Nhiều ảnh**, lưu trong **một cột** mỗi bảng (không làm bảng phụ).
- **Signed upload** (không dùng unsigned preset).
- Giới hạn **2 MB/ảnh**, **tối đa 8 ảnh mỗi bên** (8 là mặc định người thực hiện, đổi được), chỉ **jpg/png**.

## 5. Thiết kế

### 5.1 Lưu trữ (DB)

Thêm một cột `images` kiểu **`jsonb`** (mảng chuỗi URL) vào 2 bảng:

- `V17__company_images.sql`: `ALTER TABLE companies ADD COLUMN images JSONB NOT NULL DEFAULT JSON_ARRAY()::jsonb;`
- `V18__job_images.sql`: `ALTER TABLE jobs ADD COLUMN images JSONB NOT NULL DEFAULT JSON_ARRAY()::jsonb;`

> **Không dùng `DEFAULT '[]'::jsonb`.** Trên H2 2.2.224 (`MODE=PostgreSQL`, dùng cho test) literal `'[]'` bị lưu
> thành chuỗi JSON `"[]"` chứ không phải mảng. Các dòng đã có sẵn, hoặc dòng test chèn bằng SQL thô không ghi cột
> `images` (ví dụ `Nt08CompanySecurityTest`), khi đọc lên `List<String>` sẽ lỗi Jackson. `JSON_ARRAY()` trả đúng mảng
> rỗng trên cả H2 lẫn PostgreSQL 16. Chưa migration nào trong repo dùng `JSON_ARRAY()`, nên M2/M3 **bắt buộc**
> có test: chèn một dòng bằng SQL thô
> không có cột `images`, đọc lại qua entity phải ra danh sách rỗng.

Entity `Company` và `Job` thêm (theo mẫu `ai-service/.../entity/AiDraft.java`, **không** gắn `columnDefinition`
để `ddl-auto: validate` khớp trên cả H2 lẫn PostgreSQL):

```java
@JdbcTypeCode(SqlTypes.JSON)
@Column(nullable = false)
private List<String> images = new ArrayList<>();
```

> Thứ tự phần tử = thứ tự hiển thị (ảnh `[0]` là ảnh đại diện). Dự phòng nếu vẫn kẹt với `ddl-auto: validate`:
> `text[]` + converter (quyết định builder, phải báo lại trước khi đổi).

### 5.2 Ký upload (backend, dùng chung)

```
POST /companies/images/sign   (@PreAuthorize(Roles.HR))
→ { cloudName, apiKey, timestamp, signature, folder, allowedFormats }
```

- Ký bằng **API secret** (SHA-1 tham số đã sắp xếp + secret theo chuẩn Cloudinary), secret chỉ ở server.
  Tự tính chữ ký bằng `MessageDigest` + `HexFormat`, **không** thêm dependency (SDK Cloudinary không dùng).
- Tham số được ký: `allowed_formats=jpg,png`, `folder`, `timestamp`. Ký cả `allowed_formats` để Cloudinary tự
  từ chối định dạng khác, không phụ thuộc kiểm tra phía client.
- Chỉ HR đã gắn công ty đang hoạt động mới được ký: chưa gắn → 404, công ty `LOCKED` → 403 `COMPANY_LOCKED`
  (thường bị `HrLockedFilter` chặn trước với 401 `ACCOUNT_DISABLED`), thiếu cấu hình → 503 `IMAGE_UPLOAD_NOT_CONFIGURED`.
- Trình duyệt dùng kết quả POST thẳng lên `https://api.cloudinary.com/v1_1/<cloudName>/image/upload`
  (không qua gateway của ta), nhận `secure_url`.
- `folder` cố định (ví dụ `rikkei-jobs/intro`).
- Config company-service (`application.yml` + env, mặc định khớp như các service khác), thêm vào
  `AppProperties`: `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`,
  `CLOUDINARY_UPLOAD_FOLDER`, tất cả **mặc định rỗng** (trừ folder) để service và các test cũ vẫn khởi động khi
  chưa cấu hình. **Secret không bao giờ ra frontend.**

### 5.3 Nhận & lưu URL (backend)

- Thêm `List<String> images` vào `JobRequest` và `UpdateCompanyRequest` (JSON như trường thường).
- Validate (util dùng chung `CloudinaryImages`): tối đa **8** phần tử; mỗi URL ≤ 500 ký tự; không phần tử trùng;
  mỗi URL khớp **đúng host Cloudinary của nhóm** (cloudName từ config, bọc `Pattern.quote`):
  `^https://res\.cloudinary\.com/<cloudName>/image/upload/[A-Za-z0-9_\-./,]+\.(jpg|jpeg|png)$`
  và **không chứa `..`**. Tập ký tự đóng chặn `?`, `#`, khoảng trắng, dấu nháy. Cấm `..` vì trình duyệt chuẩn hoá
  `.../image/upload/../../<cloud-khác>/...` thành URL của cloud khác mà vẫn qua regex.
  Sai → 400 `VALIDATION_ERROR`, `errors.images`.
- `create`/`update` JD và `updateMine` công ty ghi mảng vào cột `images` trong cùng transaction.
  > Quyết định builder: `images == null` (không gửi) = **giữ nguyên**; `[]` = **xoá hết**; ghi rõ trong
  > Javadoc controller, khớp ngữ nghĩa "thay toàn bộ" của `PUT /jobs/{id}`.

### 5.4 Trả ra (DTO hiển thị)

- HR xem/sửa: thêm `images` vào `JobResponse` và `CompanyResponse`.
- Công khai (`PublicJobServiceImpl` dựng record positional — phải sửa cả nơi khởi tạo):
  - `PublicJobDetail` ← thêm `images` (cả mảng) → trang JD công khai.
  - `PublicJobItem` (thẻ JD trang việc làm) ← thêm `coverImage` = `images[0]` hoặc null.
  - `PublicCompanyDetail` ← thêm `images` → trang công ty công khai (`/companies/[companyId]`).
  - `PublicCompanyItem`/`PublicCompanySummary`: **không** đổi (chỉ yêu cầu ở trang công ty).

### 5.5 Frontend (web)

- Component mới `ImageGalleryField` (dùng cho cả JD lẫn công ty), hợp react-hook-form `Controller`,
  giá trị `string[]`: lưới thumbnail + nút "Thêm ảnh"; kiểm **jpg/png ≤ 2 MB** phía client (theo mẫu
  `validateLogoFile` trong `company.schema.ts`) → gọi `POST /companies/images/sign` → POST thẳng lên
  `https://api.cloudinary.com/v1_1/<cloudName>/image/upload` → nhận `secure_url` → push vào mảng; sắp thứ tự,
  xoá từng ảnh, chặn vượt **8**, có trạng thái tải + báo lỗi. Khoá nút Lưu/Gửi duyệt khi còn ảnh đang tải.
- Upload lên Cloudinary bằng **`fetch` + `FormData`**, **không** dùng axios `api` (`src/services/api.ts`): instance đó
  tự gắn bearer của ta (Cloudinary trả lỗi CORS/401) và khi lỗi mạng sẽ bật banner "Mất kết nối máy chủ" toàn app.
  Gọi endpoint ký thì vẫn dùng `api` như bình thường.
- `cloudName` lấy từ response của endpoint ký, **không** cần biến `NEXT_PUBLIC_CLOUDINARY_CLOUD_NAME`
  (`web/Dockerfile` chưa có `ARG` cho biến này). Zod phía client chỉ kiểm host `res.cloudinary.com` tổng quát,
  backend kiểm chặt theo đúng cloudName.
- Sắp thứ tự: repo chỉ có `@dnd-kit/core` (chưa có `@dnd-kit/sortable`, không thêm package). Dùng `@dnd-kit/core`
  theo mẫu `recruitment-board.tsx`, kèm nút dịch trái/phải để dùng được bằng bàn phím và trên điện thoại.
- Ảnh render bằng `<img>` thường (theo mẫu `company-mark.tsx`) kèm `loading="lazy"` và `onError` để ẩn/fallback;
  không dùng `next/image` vì `next.config.ts` chưa khai báo `res.cloudinary.com`.
- Gắn vào `job-general-step.tsx` (ô "Ảnh của JD" dưới ô Mô tả, truyền `disabled={fieldsetDisabled}`) và
  `company-profile-form.tsx` (ô "Ảnh giới thiệu công ty", thêm `"images"` vào hằng `FIELDS`).
- Schema + payload: thêm `images: string[]` (zod, max 8) vào `job.schema.ts` (`EMPTY_JOB_FORM`, `fromJob`,
  `toJobPayload`) và `company.schema.ts` (`companyProfileSchema`, `toUpdatePayload`); kiểu trong `interface/job.ts`,
  `interface/company.ts`. `createCompanySchema` của STAFF `.extend()` từ `companyProfileSchema` nên `images` phải có
  `.default([])` (backend `CreateCompanyRequest` không có `images`).
- **Mọi chỗ đọc `images`/`coverImage` phải có fallback `?? []` / `?? null`** (`toFormValues`, `fromJob`, component
  hiển thị): fixture E2E và dữ liệu cũ không có các trường này. `job-form.tsx` gom lỗi `images*` về `"images"`.
- Hiển thị — **trang công ty công khai thật và trang preview của HR là hai component khác nhau, phải sửa cả hai**:
  - Trang công ty công khai `/companies/[companyId]`: `CompanyProfile` trong `components/job-board/job-pages.tsx`
    (đọc `BoardCompanyDetail` của `services/job-board.service.ts`, thêm `images?: string[]`).
  - Trang preview công ty của HR (`/hr/company/preview`): `components/company/company-public-view.tsx`.
  - Thẻ JD ở trang việc làm: `JobCard` trong `components/job-board/job-parts.tsx` (`BoardJob` thêm
    `coverImage?: string | null`); thẻ này dùng chung ở `/jobs`, `/candidate/jobs`, trang chủ và trang công ty.
  - Trang JD công khai: `JobDetailView` trong `components/job-board/job-detail.tsx` (`BoardJobDetail` thêm
    `images?: string[]`), phục vụ cả trang chi tiết lẫn khung xem nhanh.
  - Xem trước JD của HR: `JobPreviewPane` trong `components/job/job-preview-card.tsx`.

## 6. Bảo mật

- API secret chỉ ở company-service (env) để ký; frontend chỉ nhận chữ ký một lần.
- Backend chỉ lưu URL thuộc Cloudinary cloud của nhóm (regex host + định dạng) → chặn URL lạ render ở trang công khai.
- Định dạng jpg/png được chặn cả ở client lẫn Cloudinary (tham số ký `allowed_formats=jpg,png`). Giới hạn 2 MB chỉ kiểm ở client: upload có chữ ký của Cloudinary không có tham số giới hạn dung lượng theo request; trần thật là giới hạn của gói tài khoản.
- Không nhúng ảnh vào HTML → không phát sinh bề mặt XSS mới ở tầng rich text.

## 7. Kiểm thử

- **Backend** (theo mẫu `JobRichTextApiTest`/`CompanyRichTextApiTest`): validate `images`
  (nhận URL Cloudinary hợp lệ; từ chối khác host/định dạng/`>8`); lưu & đọc lại mảng (jsonb);
  `POST /companies/images/sign` (HR ký đúng, vai trò khác 403, thiếu cấu hình 503, không lộ secret); DTO công khai
  có `images`/`coverImage`; `ddl-auto: validate` qua sau migration; dòng chèn bằng SQL thô không có cột `images`
  đọc lại ra danh sách rỗng (mục 5.1); `PUT` không gửi `images` thì giữ nguyên ảnh đã lưu.
- **Frontend:** chưa có test runner → `type-check` + `lint` + `build`; kiểm tay upload/sắp xếp/xoá/hiển thị.

## 8. Điểm cần chủ repo xác nhận

- Con số **8 ảnh/bên** — giữ hay đổi?
- **Thẻ công ty** ở trang việc làm có cần hiện ảnh không? (hiện chỉ để ở trang công ty công khai)
- Ảnh có cần **caption/alt riêng** không? (đang là non-goal)

## 9. Mốc công việc (milestones)

Thứ tự phụ thuộc: **M1** là nền, làm trước. Sau đó **M2** và **M3** độc lập nhau (làm song song/đổi thứ tự được).
**M4** cần M1+M2; **M5** cần M1+M3. Mỗi mốc chạy và test được riêng.

**Đánh dấu chạm tài liệu:** **Không mốc nào** sửa `docs/mock-contract.md` hay `docs/conventions.md`
(Cloudinary là dịch vụ ngoài thật, không phải mock; không đổi hợp đồng API nội bộ hay vai trò). Nếu nhóm
muốn ghi nhận dịch vụ ngoài mới + biến env vào tài liệu kiến trúc thì chỗ đó là `docs/architecture/service-conventions.md`,
**không** phải hai file trên — và theo quy ước sẽ **dừng hỏi chủ repo trước khi sửa bất kỳ tài liệu nhóm nào**.
Việc đó **không** nằm trong các task dưới đây.

### M1 — Lõi Cloudinary: cấu hình + ký upload + validate URL (backend)
_Chạy/test riêng: service khởi động, gọi `POST /companies/images/sign` nhận chữ ký; validator có unit test._
1. Thêm cấu hình Cloudinary vào `AppProperties` (cloudName/apiKey/apiSecret/folder) + `application.yml`, mặc định rỗng.
2. Khai báo env cho backend: `.env.example` và `compose.yaml` (service `company-service`). Không có biến `NEXT_PUBLIC_*`.
3. Mã lỗi `IMAGE_UPLOAD_NOT_CONFIGURED` (503) trong `CompanyErrorCode`.
4. `CloudinarySignatureService`: tự tính chữ ký SHA-1 (ký `allowed_formats`, `folder`, `timestamp`), kiểm HR có công ty đang hoạt động.
5. Controller `POST /companies/images/sign` (HR-only) trả `{cloudName, apiKey, timestamp, signature, folder, allowedFormats}`.
   Không sửa `CompanySecurityConfig` (đã bảo vệ sẵn); test chứng minh.
6. Util validate URL ảnh dùng chung (`CloudinaryImages`): host theo config, jpg/png, ≤8, độ dài, không `..`, không trùng.
7. Test: HR ký đúng công thức; vai trò khác 403; chưa gắn công ty 404; thiếu cấu hình 503; không lộ secret; unit test validator.
- _Chạm mock-contract/conventions: **Không.**_

### M2 — Ảnh công ty, backend (DN-01)
_Chạy/test riêng: `GET/PUT /companies/me` và `GET /public/companies/{id}` có `images` end-to-end._
1. Migration `V17__company_images.sql` (cột `JSONB`, `DEFAULT JSON_ARRAY()::jsonb`, xem mục 5.1).
2. `Company` entity: thêm `List<String> images` (`@JdbcTypeCode(SqlTypes.JSON)`, không `columnDefinition`).
3. `UpdateCompanyRequest`: thêm `images` + validate qua `CloudinaryImages` (M1).
4. `CompanyResponse` + `CompanyMapper`: thêm `images`.
5. `CompanyServiceImpl.updateMine`: lưu `images` (null=giữ, []=xoá).
6. `PublicCompanyDetail`: thêm `images`; cập nhật `PublicJobServiceImpl.company(...)`.
7. Test: lưu/đọc `images`; từ chối URL lạ/`>8`; `PUT` không gửi `images` thì giữ nguyên; public detail trả `images`;
   dòng chèn bằng SQL thô không có cột `images` đọc ra `[]`; `ddl validate` qua.
- _Chạm mock-contract/conventions: **Không.**_

### M3 — Ảnh JD, backend (DN-02)
_Chạy/test riêng: `POST/PUT/GET /jobs` và `GET /public/jobs` + `/public/jobs/{id}` có ảnh end-to-end._
1. Migration `V18__job_images.sql` (cột `JSONB`, `DEFAULT JSON_ARRAY()::jsonb`, xem mục 5.1).
2. `Job` entity: thêm `List<String> images` (`@JdbcTypeCode(SqlTypes.JSON)`, không `columnDefinition`).
3. `JobRequest`: thêm `images` + validate qua `CloudinaryImages` (M1).
4. `JobResponse` + `JobMapper`: thêm `images`; `JobServiceImpl.create/update` lưu `images` (null=giữ, []=xoá).
5. `PublicJobDetail`: thêm `images`; cập nhật `PublicJobServiceImpl.get(...)`.
6. `PublicJobItem`: thêm `coverImage`=`images[0]`; cập nhật `PublicJobServiceImpl.items(...)`.
7. Test: create/update JD với `images`; validate; `PUT` không gửi `images` thì giữ nguyên; public detail có `images`,
   list có `coverImage`; dòng chèn bằng SQL thô không có cột `images` đọc ra `[]`; `ddl validate` qua.
- _Chạm mock-contract/conventions: **Không.**_

### M4 — Ảnh công ty, frontend (DN-01)
_Cần M1+M2. Chạy/test riêng: trang sửa công ty upload được ảnh; trang công ty công khai hiện ảnh._
1. Component `ImageGalleryField` (upload qua sign → `fetch` lên Cloudinary, sắp xếp bằng `@dnd-kit/core` + nút dịch,
   xoá, giới hạn 8/2MB/jpg-png).
2. Gắn vào `company-profile-form.tsx` (ô "Ảnh giới thiệu công ty", thêm `"images"` vào `FIELDS`).
3. Kiểu + schema + payload công ty: `interface/company.ts`, `company.schema.ts` (zod max 8; `createCompanySchema` dùng
   `.default([])`), fallback `?? []` ở `toFormValues`.
4. Hiển thị ở trang công ty công khai thật: `CompanyProfile` trong `job-board/job-pages.tsx` + `BoardCompanyDetail`.
5. Hiển thị ở trang preview công ty của HR: `company/company-public-view.tsx`.
6. `type-check` + `lint` + `build`; chạy lại E2E `ui01-hr-company-logo.spec.ts`, `hr-workspace.spec.ts`; kiểm tay luồng.
- _Chạm mock-contract/conventions: **Không.**_

### M5 — Ảnh JD, frontend (DN-02)
_Cần M1+M3. Chạy/test riêng: form JD upload được ảnh; trang việc làm + trang JD hiện ảnh._
1. Gắn `ImageGalleryField` (từ M4) vào `job-general-step.tsx` (ô "Ảnh của JD" dưới Mô tả, `disabled={fieldsetDisabled}`).
2. Kiểu + schema: `interface/job.ts`, `job.schema.ts` (`EMPTY_JOB_FORM`, `fromJob` có `?? []`, `toJobPayload`, zod max 8);
   `job-form.tsx` gom lỗi `images*` về `"images"` và khoá Lưu/Gửi duyệt khi ảnh đang tải.
3. Hiển thị ở trang JD công khai: `JobDetailView` trong `job-board/job-detail.tsx` + `BoardJobDetail.images`.
4. Hiển thị `coverImage` trên `JobCard` trong `job-board/job-parts.tsx` + `BoardJob.coverImage` (fallback khi rỗng).
5. Hiển thị trong `JobPreviewPane` (`job/job-preview-card.tsx`).
6. `type-check` + `lint` + `build`; chạy lại E2E `ui02-rich-text-job.spec.ts`, `dn04-job-board.spec.ts`; kiểm tay.
- _Chạm mock-contract/conventions: **Không.**_

## 10. Rủi ro & điểm người thực hiện tự quyết

- Cloudinary lỗi/mạng → upload thất bại; HR vẫn lưu JD/công ty không kèm ảnh (ảnh là tuỳ chọn). Hiển thị phụ thuộc CDN Cloudinary.
- **Builder tự quyết:** số thứ tự migration nếu nhánh khác vừa thêm; tên field `coverImage`; giá trị mặc định folder; mặc định 8 ảnh (đổi được).
- **Đã chốt, không còn là quyết định builder:** map jsonb theo mẫu `AiDraft` với `DEFAULT JSON_ARRAY()::jsonb` (mục 5.1); chữ ký tự tính, không dùng SDK (mục 5.2).
