# Chi nhánh công ty: HR quản lý chi nhánh, JD gắn một chi nhánh

Mã task: **DN-01** (API hồ sơ công ty), **DN-02** (JD), **DN-05** (giao diện). Ảnh hưởng nhẹ tới DN-07 (xem mục "Ảnh hưởng tới DN-07").

## Ý định

Một công ty có nhiều chi nhánh. HR là chung cho cả công ty, không phân quyền theo chi nhánh. HR khai báo chi nhánh trong hồ sơ công ty, và mỗi JD tuyển cho **đúng một** chi nhánh. Mục đích là JD ghi đúng địa điểm làm việc mà không phải gõ tay `city`/`address` mỗi lần.

## Mục tiêu

- HR xem, thêm, sửa và ngừng hoạt động chi nhánh của công ty mình.
- HR chọn chi nhánh khi tạo hoặc sửa JD; thành phố và địa chỉ của JD tự lấy từ chi nhánh.
- JD cũ (không có chi nhánh) vẫn chạy bình thường.

## Không làm (non-goals)

- Không phân quyền HR theo chi nhánh. Không đổi JWT, không thêm `branchId` vào `company_hr`.
- Không có chi nhánh "trụ sở" riêng. `address`/`city` của công ty giữ nguyên, `PUT /companies/me` không đổi.
- Một JD chỉ một chi nhánh, không có bảng nối nhiều-nhiều.
- Không sửa trang công khai và trang ứng tuyển (UI-01), recruitment-service (UT), DN-03, DN-04, DN-06. Không thêm chi nhánh vào `StaffJobItem`.
- Không xoá cứng chi nhánh.

## Điều không được làm hỏng (anti-goals)

- Địa chỉ của JD đang đăng công khai không được đổi mà không qua staff duyệt.
- HR không tạo được JD gắn chi nhánh của công ty khác.
- `GET /public/jobs` và bộ lọc `city` (UI-01) phải chạy y như trước, không phải sửa.

## Ràng buộc

- `docs/mock-contract.md` và `docs/conventions.md` không đụng tới.
- Công ty lấy từ JWT qua `company_hr`; không đọc `companyId` từ body hay URL. Chi nhánh của công ty khác và id không tồn tại cùng trả 404 `NOT_FOUND`.
- Service JPA chạy `ddl-auto: validate`, nên mọi thay đổi bảng cần migration Flyway. Số migration hiện tại cao nhất của company-service là `V10`; dùng `V11__company_branches.sql` (bảng chi nhánh, M1) và `V12__job_branch.sql` (cột `jobs.branch_id`, M2); kiểm tra lại số trước khi merge nếu nhánh khác đã lấy `V11`/`V12`.
- Thông báo và `message` lỗi viết tiếng Việt.

## Các cách đã cân nhắc

| Cách | Ưu | Nhược | Kết quả |
|---|---|---|---|
| **A. Chi nhánh là địa điểm, HR chung toàn công ty** | Không đụng JWT hay phân quyền | Không giới hạn được HR theo chi nhánh | **Chọn** (HR chung theo yêu cầu) |
| B. A cộng gắn HR với chi nhánh để lọc | Có nhãn và bộ lọc | Chưa có nhu cầu | Không chọn |
| C. Phân quyền HR theo chi nhánh | Cô lập dữ liệu | Đổi JWT, mọi truy vấn trên 3 service | Không chọn |

Cách lưu địa điểm của JD:

| Cách | Kết quả |
|---|---|
| **Chụp** `city`/`address` từ chi nhánh vào JD lúc lưu | **Chọn.** `PublicJobSpecifications` và UI-01 không phải đổi. Địa chỉ JD đang đăng không đổi khi chi nhánh bị sửa |
| Bỏ hai cột, join sang chi nhánh | Không chọn. Bắt UI-01 và truy vấn công khai đổi theo, và địa chỉ JD đã duyệt đổi mà không qua duyệt |

## Thiết kế

### Dữ liệu

Bảng `company_branch`:

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID, PK | |
| `company_id` | UUID, NOT NULL, FK `companies` | có index |
| `name` | VARCHAR(255), NOT NULL | duy nhất trong cùng công ty (không phân biệt hoa thường), kiểm tra qua `name_lower` |
| `name_lower` | VARCHAR(255), NOT NULL | tên đã `strip()` và `toLowerCase(Locale.ROOT)`, gán ở entity; `UNIQUE (company_id, name_lower)`. Không dùng `LOWER(name)` trong chỉ mục vì H2 (`MODE=PostgreSQL`) của test không chạy được |
| `city` | VARCHAR(100), NOT NULL | cùng giới hạn với `jobs.city` để chụp sang JD (M2) không tràn cột |
| `address` | VARCHAR(255), NOT NULL | cùng giới hạn với `jobs.address` |
| `status` | VARCHAR(16), NOT NULL | `ACTIVE` hoặc `INACTIVE`, mặc định `ACTIVE` |
| `created_at`, `updated_at` | TIMESTAMPTZ | theo cách các bảng hiện có |

Bảng `jobs` thêm `branch_id UUID NULL`, FK tới `company_branch(id)`, có index (migration `V12`, tách riêng để M1 chạy được mà chưa đụng bảng `jobs`). Không backfill: JD cũ để NULL.

### API cho HR (`/companies/me/branches`, vai trò `HR`)

| Endpoint | Kết quả | Lỗi |
|---|---|---|
| `GET /companies/me/branches?status=` | 200, danh sách chi nhánh của công ty (mặc định cả hai trạng thái, đang hoạt động xếp trước) | |
| `POST /companies/me/branches` | 201 `BranchResponse` | 400 `VALIDATION_ERROR`; 409 `CONFLICT` trùng tên; 403 `COMPANY_LOCKED` |
| `PUT /companies/me/branches/{id}` | 200 `BranchResponse` (`name`, `city`, `address`) | 404; 400; 409 trùng tên; 403 `COMPANY_LOCKED` |
| `PATCH /companies/me/branches/{id}/status` | 200 `BranchResponse` (`ACTIVE` hoặc `INACTIVE`) | 404; 400; 403 `COMPANY_LOCKED` |

Body không bao giờ quyết định `companyId` hay `status` khi tạo. Sửa chi nhánh **không** cập nhật các JD đã chụp.

### JD (DN-02)

- `JobRequest` thêm `branchId` (UUID, tuỳ chọn). `JobResponse` thêm `branchId` và `branchName`.
- Khi `branchId` có giá trị: chi nhánh phải thuộc công ty của HR và `ACTIVE`, nếu không thì 400 (chi nhánh công ty khác hoặc không tồn tại: 404 để không lộ id). Backend ghi đè `city` và `address` của JD bằng giá trị của chi nhánh; `city`/`address` gõ trong body bị bỏ qua.
- Khi `branchId` rỗng: giữ hành vi cũ (`city`/`address` nhận từ body), để JD cũ và công ty chưa khai chi nhánh chạy như trước.
- **Gửi duyệt** (`POST /jobs/{id}/submit`, và sửa JD `APPROVED`/`REJECTED` đi qua kiểm tra gửi duyệt): nếu công ty có ít nhất một chi nhánh `ACTIVE` thì `branchId` bắt buộc, và chi nhánh đó phải còn `ACTIVE`. Lỗi 400 `VALIDATION_ERROR` (`errors.branchId`) với thông báo tiếng Việt. Lưu nháp không bắt buộc.
- JD đang `PENDING`/`APPROVED`/`CLOSED` giữ nguyên địa điểm đã chụp dù chi nhánh sau đó bị ngừng hoạt động.

### Giao diện (web)

- DN-05: tab "Chi nhánh" ở `/hr/company` (danh sách, thêm, sửa, ngừng/mở lại hoạt động).
- DN-02: form tạo/sửa JD có ô chọn chi nhánh (chỉ liệt kê chi nhánh `ACTIVE`); thành phố và địa chỉ hiển thị chỉ đọc khi đã chọn chi nhánh. Với JD cũ chưa có chi nhánh, hai ô này vẫn nhập tay như trước nếu công ty chưa có chi nhánh nào.

### Ảnh hưởng tới DN-07

Đã kiểm tra `StaffJobService`, `StaffJobDtos`, DN-07:

- Duyệt, trả lại, đóng, job tự đóng quá hạn và khoá công ty không đọc `branch_id`, không đổi. Duyệt không kiểm tra lại chi nhánh.
- `StaffJobDetail` bọc `JobResponse`, nên chi tiết JD của staff tự có `branchId`, `branchName` (chỉ thêm trường). `StaffJobItem` không đổi.
- `JobResponse` là record dùng chung: mọi chỗ gọi constructor (mapper, test) phải sửa theo, rồi chạy lại toàn bộ test DN-07.
- Thêm một dòng vào `DN-07-job-review.md` nói `StaffJobDetail.job` có thêm hai trường.

## Kiểm thử

- Kiểm thử API company-service: CRUD chi nhánh, chi nhánh công ty khác trả 404, trùng tên 409, công ty bị khoá 403; JD chụp địa điểm và bỏ qua `city`/`address` trong body; chi nhánh `INACTIVE` bị từ chối; gửi duyệt bắt buộc `branchId` khi công ty có chi nhánh `ACTIVE`, và không bắt khi chưa có; sửa JD `APPROVED` đi qua cùng kiểm tra; sửa địa chỉ chi nhánh không đổi JD đã chụp.
- Kiểm thử persistence/migration trên H2 theo mẫu `JobPersistenceTest`.
- Chạy lại toàn bộ test DN-07 và `PublicJobApiTest` để chắc không hồi quy.
- Web: `type-check`, `lint`, `build` ở máy trước khi mở PR.

## Các milestone

Mỗi milestone chạy và kiểm thử được riêng: kết thúc milestone là `mvn ... test` (hoặc `type-check`/`lint`/`build` với web) xanh và có một cách tự tay thử được. Thứ tự phụ thuộc: M1 → M2 → M3/M4 (M3 và M4 song song được sau khi M1 và M2 xong) → M5. Mỗi milestone tự cập nhật tài liệu của phần mình.

### Chạm `docs/mock-contract.md` hoặc `docs/conventions.md`

**Không milestone nào chạm hai file này.** Thiết kế không thêm endpoint hệ thống ngoài (mock-contract) và không thêm API nội bộ `/internal/**`, vai trò, tài khoản mẫu hay mã kỹ năng (conventions). `JobApplicationContextResponse` và các API nội bộ hiện có giữ nguyên. Nếu trong lúc làm có task nào buộc phải sửa một trong hai file, phải dừng và hỏi trước, rồi đánh dấu **[CHẠM mock-contract]** hoặc **[CHẠM conventions]** ngay tại task đó.

### M1. Backend chi nhánh công ty (DN-01)

Chạy riêng: company-service có API chi nhánh, chưa liên quan tới JD. Thử bằng `DN-01.http` hoặc test.

1. Migration `V11__company_branches.sql` cho bảng `company_branch` (FK, index `company_id`, unique tên không phân biệt hoa thường theo công ty).
2. Entity `CompanyBranch`, enum `BranchStatus`, `CompanyBranchRepository` (truy vấn luôn lọc theo `company_id`).
3. DTO `BranchRequest`, `BranchResponse`, `BranchStatusRequest` (validation tiếng Việt) và `BranchMapper`.
4. `BranchService` (interface + impl): lấy công ty từ `userId` qua `company_hr`, chặn công ty bị khoá (`COMPANY_LOCKED`), trùng tên (409), chi nhánh công ty khác hoặc không có (404).
5. `BranchController` với bốn endpoint dưới `/companies/me/branches`, `@PreAuthorize(Roles.HR)`.
6. Test API: CRUD, chéo công ty 404, trùng tên 409, công ty khoá 403, validation 400.
7. Test persistence/migration trên H2 theo mẫu `JobPersistenceTest`.
8. Cập nhật `DN-01-company-hr.md`, `company-openapi.yaml` và mục chi nhánh trong `DN-01.http`.

### M2. JD gắn một chi nhánh (DN-02, ảnh hưởng nhẹ DN-07)

Chạy riêng: dựa trên bảng của M1, JD nhận `branchId` và chụp địa điểm. Thử bằng `DN-02.http` hoặc test.

1. Migration `V12__job_branch.sql`: `jobs.branch_id` nullable, FK, index.
2. `Job` entity thêm `branchId`; `JobRequest` thêm `branchId`; `JobResponse` thêm `branchId`, `branchName` (sửa mọi chỗ gọi constructor, kể cả test).
3. `JobMapper` và truy vấn lấy `branchName` gộp cho cả trang (không N+1).
4. Tạo/sửa JD: kiểm tra chi nhánh thuộc công ty và `ACTIVE`, ghi đè `city`/`address` từ chi nhánh, bỏ qua `city`/`address` trong body khi có `branchId`.
5. Kiểm tra gửi duyệt: công ty có chi nhánh `ACTIVE` thì `branchId` bắt buộc và phải còn `ACTIVE`; áp dụng cho `submit` và cho sửa JD `APPROVED`/`REJECTED`; lưu nháp không bắt buộc.
6. Test JD: chụp địa điểm, chi nhánh khác công ty 404, inactive bị từ chối, ràng buộc gửi duyệt cả hai chiều (có và chưa có chi nhánh), sửa địa chỉ chi nhánh không đổi JD đã chụp, JD cũ không `branchId` vẫn chạy.
7. Chạy lại toàn bộ test DN-07, DN-06 và `PublicJobApiTest` để chắc không hồi quy.
8. Cập nhật `DN-02-jobs.md`, một dòng ở `DN-07-job-review.md`, `company-openapi.yaml` và `DN-02.http`.

### M3. Web: tab "Chi nhánh" ở hồ sơ công ty (DN-05)

Chạy riêng: dùng API M1, không cần M2. Thử bằng `npm run dev` với HR đăng nhập ở `/hr/company`.

1. Kiểu dữ liệu `Branch` và hàm gọi API chi nhánh trong `src/services/` (dùng instance axios chung, chuẩn hoá lỗi `ApiError`).
2. Hook TanStack Query cho danh sách, thêm, sửa, đổi trạng thái (làm mới danh sách sau khi ghi).
3. Schema zod và form thêm/sửa chi nhánh (react-hook-form, thông báo tiếng Việt).
4. Danh sách chi nhánh: trạng thái đang hoạt động/ngừng, trạng thái rỗng và lỗi.
5. Hộp xác nhận và thao tác ngừng hoặc mở lại hoạt động.
6. Gắn tab "Chi nhánh" vào trang `/hr/company`; ẩn thao tác ghi khi công ty bị khoá (đọc `COMPANY_LOCKED`).
7. Chạy `type-check`, `lint`, `build`; thử tay thêm, sửa, ngừng hoạt động.
8. Cập nhật `DN-05-company-hr-ui.md`.

### M4. Web: chọn chi nhánh trong form JD (DN-02)

Chạy riêng: cần API M1 và M2 đã có. Thử bằng form tạo/sửa JD của HR.

1. Thêm `branchId`, `branchName` vào kiểu `Job` và schema zod của form JD.
2. Ô chọn chi nhánh (chỉ liệt kê chi nhánh `ACTIVE`, lấy từ hook của M3).
3. Thành phố và địa chỉ hiển thị chỉ đọc, tự điền khi chọn chi nhánh; nhập tay như cũ khi công ty chưa có chi nhánh.
4. Xử lý lỗi 400 `errors.branchId` khi gửi duyệt, hiển thị ngay dưới ô chọn.
5. Trường hợp JD gắn chi nhánh đã ngừng hoạt động: hiển thị tên chi nhánh, yêu cầu chọn lại khi sửa để gửi duyệt.
6. Chạy `type-check`, `lint`, `build`; thử tay luồng tạo nháp, gửi duyệt thiếu chi nhánh, gửi duyệt đủ.
7. Cập nhật `DN-02-jobs.md` (phần giao diện) và ảnh chụp hoặc mô tả thử tay nếu tài liệu có mục này.

### M5. Dữ liệu demo, hồi quy và nghiệm thu

Chạy riêng: chỉ phụ thuộc M1 đến M4 đã xong, không thêm chức năng.

1. `DevDataSeeder` của company-service thêm vài chi nhánh cho công ty mẫu A (chạy lại không trùng, UUID cố định, chỉ khi profile `dev`).
2. Gắn một số JD seed vào chi nhánh; giữ ít nhất một JD không chi nhánh để thử JD cũ.
3. `mvn -f server/pom.xml clean test` toàn bộ backend.
4. Web: `npm run type-check`, `npm run lint`, `npm run build`.
5. Chạy thử từ đầu đến cuối bằng gateway: HR thêm chi nhánh, tạo JD, gửi duyệt, STAFF duyệt và thấy `branchName` ở chi tiết JD, JD hiện công khai với đúng thành phố.
6. Rà soát nhất quán `DN-01`, `DN-02`, `DN-05`, `DN-07` và OpenAPI; xác nhận không file nào chạm `mock-contract.md` hay `conventions.md` (`git diff --stat`).

## Tài liệu cần cập nhật

`DN-01-company-hr.md` (bảng và API chi nhánh), `DN-02-jobs.md` (`branchId`, quy tắc gửi duyệt), `DN-05-company-hr-ui.md` (tab Chi nhánh), `DN-07-job-review.md` (một dòng), kèm `company-openapi.yaml` và các file `.http` tương ứng.

## Quyết định đã chốt trong cuộc trao đổi

- HR chung cho cả công ty, không phân theo chi nhánh.
- HR tự quản lý chi nhánh trong hồ sơ công ty; STAFF tạo công ty không nhập chi nhánh.
- Một JD gắn đúng một chi nhánh.
- Ràng buộc chi nhánh áp dụng ở mọi lần gửi duyệt, kể cả sửa JD đã duyệt.
- Sửa chi nhánh không lan sang các JD đã chụp.

## Việc để người thực hiện quyết định

- Tên cột, kiểu chuỗi và độ dài cụ thể, tên chỉ mục.
- Thông báo lỗi tiếng Việt chính xác.
- Bố cục tab "Chi nhánh" và cách hiển thị thành phố/địa chỉ chỉ đọc trong form JD.
- Có ghi `company_actions` cho thao tác chi nhánh hay không (mặc định: không, vì ngoài phạm vi).
