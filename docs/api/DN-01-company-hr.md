# DN-01 · Hồ sơ doanh nghiệp và tài khoản HR

| Mục | Giá trị |
| --- | --- |
| Mã task | DN-01 |
| Service | `company-service` (cổng 8085) qua `api-gateway`; gọi API nội bộ của `identity-service` (cổng 8081) |
| Frontend | trang `/hr/company` (`web/src/app/(pages)/(app)/hr/company`) |
| Phụ thuộc | NT-01 (JWT, bảng `users`, gửi email qua MailHog) |
| OpenAPI | [company-openapi.yaml](company-openapi.yaml), [identity-openapi.yaml](identity-openapi.yaml) (tag `internal`) |
| Request mẫu | [DN-01.http](DN-01.http) |

## 1. Mục tiêu

- **Cán bộ (`STAFF`)** tạo công ty và cấp tài khoản HR cho công ty đó. HR nhận email chứa mật khẩu tạm, đăng nhập lần đầu bị bắt đổi mật khẩu.
- **HR** xem, sửa hồ sơ và tải logo của **đúng công ty của mình**. Công ty được xác định từ `userId` trong JWT qua bảng `company_hr`; backend không đọc `companyId` hay `id` nào từ body hoặc URL.

## 2. Cơ sở dữ liệu

Schema Postgres riêng `company` (`COMPANY_DB_SCHEMA`), do Flyway tạo ở migration `V1__company_init.sql`. Bảng của identity (`users`...) vẫn ở schema mặc định; hai service không join chéo.

### `companies`

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `id` | UUID, PK | |
| `name` | VARCHAR(255), NOT NULL | |
| `tax_code` | VARCHAR(13), NOT NULL, UNIQUE | 10 hoặc 13 chữ số (CHECK độ dài; chữ số do `@Pattern` ở API kiểm) |
| `industry` | VARCHAR(100) | |
| `size` | VARCHAR(10) | CHECK `1-50`, `51-200`, `201-1000`, `1000+` |
| `address` / `city` / `website` | VARCHAR | `website` rỗng hoặc bắt đầu `http://`, `https://` |
| `logo_url` | VARCHAR(500) | đường dẫn tương đối `/companies/logos/<uuid>.<jpg|png>` |
| `description` | TEXT | |
| `images` | JSONB, NOT NULL, mặc định `[]` | URL ảnh giới thiệu theo thứ tự hiển thị, tối đa 8 phần tử (`V17__company_images.sql`, mặc định `JSON_ARRAY()`); `[0]` là ảnh đầu |
| `status` | VARCHAR(10), NOT NULL, mặc định `ACTIVE` | CHECK `ACTIVE`, `LOCKED` |
| `created_by` | UUID, NOT NULL | `userId` của cán bộ tạo |
| `created_at`, `updated_at` | TIMESTAMPTZ | |

### `company_hr`

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `user_id` | UUID, PK | `users.id` bên identity (không có FK chéo schema). Mỗi HR thuộc đúng một công ty |
| `company_id` | UUID, NOT NULL, FK → `companies.id` | có index `idx_company_hr_company_id` |
| `created_at`, `updated_at` | TIMESTAMPTZ | |

### `company_branch`

Tạo ở migration `V11__company_branches.sql`. Lưu các chi nhánh (địa điểm làm việc) của công ty; HR quản lý chung cho cả công ty, không phân quyền theo chi nhánh.

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `id` | UUID, PK | |
| `company_id` | UUID, NOT NULL, FK → `companies.id` | chỉ mục `ix_company_branch_company (company_id, status)` |
| `name` | VARCHAR(255), NOT NULL | tên chi nhánh (đã cắt khoảng trắng hai đầu) |
| `name_lower` | VARCHAR(255), NOT NULL | tên chuẩn hoá (`strip()` + chữ thường), ràng buộc `UNIQUE (company_id, name_lower)` (`uq_company_branch_name`) để bảo đảm tên duy nhất không phân biệt hoa thường trong cùng công ty |
| `city` | VARCHAR(100), NOT NULL | cùng giới hạn với `jobs.city` |
| `address` | VARCHAR(255), NOT NULL | cùng giới hạn với `jobs.address` |
| `status` | VARCHAR(16), NOT NULL, mặc định `ACTIVE` | CHECK `ACTIVE`, `INACTIVE` |
| `created_at`, `updated_at` | TIMESTAMPTZ, NOT NULL | |

## 3. API

Qua gateway `http://localhost:8080/api/v1` (gateway bỏ `/api/v1`, service map ở `/staff/companies/**` và `/companies/**`). Thành công trả thẳng DTO, lỗi là `{code, message, errors?}`. Đặc tả đầy đủ và mã lỗi từng endpoint: [company-openapi.yaml](company-openapi.yaml).

| Endpoint | Vai trò | Thành công | Lỗi chính |
| --- | --- | --- | --- |
| `POST /staff/companies` | `STAFF` | 201 `CompanyResponse` | 400 `VALIDATION_ERROR` (`errors.taxCode`...), 409 `CONFLICT` (trùng mã số thuế) |
| `POST /staff/companies/{id}/hr-accounts` | `STAFF` | 201 `HrAccountResponse` | 404 `NOT_FOUND`, 403 `COMPANY_LOCKED`, 409 `CONFLICT` (email đã dùng), 503 `EXTERNAL_UNAVAILABLE` |
| `GET /companies/me` | `HR` | 200 `CompanyResponse` | 404 `NOT_FOUND` (HR chưa gán công ty) |
| `PUT /companies/me` | `HR` | 200 `CompanyResponse` | 400 `VALIDATION_ERROR`, 401 `ACCOUNT_DISABLED` (công ty bị khoá, DN-07) |
| `POST /companies/me/logo` (multipart, phần `file`) | `HR` | 200 `CompanyResponse` | 400 `FILE_TOO_LARGE` / `INVALID_FILE_TYPE`, 401 `ACCOUNT_DISABLED` (công ty bị khoá, DN-07) |
| `GET /companies/logos/{fileName}` | công khai | 200 ảnh | 404 `NOT_FOUND` |
| `POST /companies/images/sign` | `HR` | 200 `CloudinarySignResponse`: `{cloudName, apiKey, timestamp, signature, folder, allowedFormats}` | 403 `COMPANY_LOCKED` (công ty bị khoá; thường `HrLockedFilter` trả 401 `ACCOUNT_DISABLED` trước), 404 `NOT_FOUND` (HR chưa gán công ty), 503 `IMAGE_UPLOAD_NOT_CONFIGURED` (chưa cấu hình Cloudinary) |
| `GET /companies/me/branches` (query tuỳ chọn `status`) | `HR` | 200 `BranchResponse[]` (mặc định cả hai trạng thái, `ACTIVE` xếp trước) | 400 `BAD_REQUEST` (`status` sai giá trị), 401 `ACCOUNT_DISABLED` (công ty bị khoá, DN-07), 404 `NOT_FOUND` (HR chưa gán công ty) |
| `POST /companies/me/branches` | `HR` | 201 `BranchResponse` | 400 `VALIDATION_ERROR`, 401 `ACCOUNT_DISABLED` (công ty bị khoá, DN-07), 404 `NOT_FOUND` (HR chưa gán công ty), 409 `CONFLICT` (trùng tên trong công ty) |
| `PUT /companies/me/branches/{id}` | `HR` | 200 `BranchResponse` | 400 `VALIDATION_ERROR`, 401 `ACCOUNT_DISABLED` (công ty bị khoá, DN-07), 404 `NOT_FOUND` (không tồn tại hoặc thuộc công ty khác), 409 `CONFLICT` (trùng tên trong công ty) |
| `PATCH /companies/me/branches/{id}/status` | `HR` | 200 `BranchResponse` (`ACTIVE` / `INACTIVE`) | 400 `VALIDATION_ERROR` / `BAD_REQUEST`, 401 `ACCOUNT_DISABLED` (công ty bị khoá, DN-07), 404 `NOT_FOUND` (không tồn tại hoặc thuộc công ty khác) |

Mọi endpoint có token còn thêm: 401 `UNAUTHORIZED`, 403 `FORBIDDEN` (sai vai trò), 403 `MUST_CHANGE_PASSWORD`. Đường dẫn không tồn tại → 404 `NOT_FOUND`, sai phương thức → 405 `METHOD_NOT_ALLOWED`, sai `Content-Type` → 415 `UNSUPPORTED_MEDIA_TYPE`.

Công ty bị khoá (DN-07, [DN-07-job-review.md](DN-07-job-review.md)): HR của công ty `LOCKED` không đăng nhập được (identity trả 403 `ACCOUNT_DISABLED` "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng") và token đang còn hạn bị `HrLockedFilter` chặn 401 `ACCOUNT_DISABLED` ở **mọi** endpoint của company-service, kể cả `GET /companies/me`. Trước DN-07, HR của công ty `LOCKED` vẫn đọc được và chỉ nhận 403 `COMPANY_LOCKED` khi ghi; nhánh 403 này còn giữ trong code làm lớp phòng thủ thứ hai nhưng HR không còn chạm tới. `POST /staff/companies/{id}/hr-accounts` cho công ty bị khoá vẫn trả 403 `COMPANY_LOCKED`.

Quy tắc dữ liệu:

- Mã số thuế: `^(\d{10}|\d{13})$`, thông báo "Mã số thuế phải gồm 10 hoặc 13 chữ số". Duy nhất toàn hệ thống.
- Quy mô: `1-50`, `51-200`, `201-1000`, `1000+`. Chuỗi rỗng hoặc `null` ở các trường tuỳ chọn được lưu thành `null`.
- `PUT /companies/me` chỉ nhận `name` (bắt buộc), `industry`, `size`, `address`, `city`, `website`, `description`. Không có `id`, `taxCode`, `status`, `logoUrl`; trường lạ trong body bị bỏ qua.
- Logo: JPG (`FF D8 FF`) hoặc PNG (`89 50 4E 47 0D 0A 1A 0A`) kiểm theo **nội dung tệp**, tối đa 2 MB (`2 * 1024 * 1024` byte). Giới hạn multipart của Spring là 3 MB; vượt quá cũng trả 400 `FILE_TOO_LARGE`. Tệp lưu ở `COMPANY_UPLOAD_DIR` với tên `<uuid>.<jpg|png>` do server sinh; logo cũ bị xoá sau khi logo mới đã lưu.
- Ảnh giới thiệu (`images`, dùng chung cho công ty và JD): mảng URL theo thứ tự hiển thị, không lưu tệp trên server. `PUT /companies/me` và `PUT /companies/{id}`: không gửi `images` (hoặc gửi `null`) thì giữ nguyên ảnh đang lưu; `[]` thì xoá hết. Tối đa 8 ảnh; mỗi URL không rỗng, tối đa 500 ký tự, không trùng nhau. URL phải có dạng `https://res.cloudinary.com/<cloudName>/image/upload/<đường dẫn>.<jpg|jpeg|png>`, với `<cloudName>` là cloud cấu hình của hệ thống; đường dẫn chỉ gồm chữ, số, `_ - . / ,` và không chứa `..`. Vi phạm → 400 `VALIDATION_ERROR`, `errors.images` (ví dụ "Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống", "Ảnh bị trùng", "Tối đa 8 ảnh"). URL đã có sẵn trên bản ghi và được gửi lại thì không kiểm lại host và định dạng, để đổi hoặc mất cấu hình Cloudinary không chặn HR lưu; các kiểm tra số lượng, rỗng, trùng và độ dài vẫn áp dụng cho mọi URL. Có URL mới mà chưa cấu hình Cloudinary → 400 "Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh".
- `GET /companies/me` và `PUT /companies/me` trả `images`; trang công ty công khai `GET /public/companies/{id}` trả `images` theo thứ tự hiển thị (`[]` khi chưa có ảnh).
- Ký upload `POST /companies/images/sign` (HR, không có body): response gồm `cloudName`, `apiKey`, `timestamp`, `signature`, `folder` (mặc định `rikkei-jobs/intro`) và `allowedFormats` (`jpg,png`). Chữ ký được tính bằng API secret ở backend trên `allowed_formats`, `folder` và `timestamp`; response không bao giờ chứa API secret. Frontend POST thẳng tệp lên `https://api.cloudinary.com/v1_1/<cloudName>/image/upload` kèm các trường trả về, lấy `secure_url` rồi lưu vào `images`; bước này không đi qua gateway và không gửi bearer của hệ thống. Cloudinary không có tham số giới hạn dung lượng theo từng request, nên giới hạn 2 MB chỉ kiểm ở giao diện. Cấu hình `CLOUDINARY_*`: xem [deploy.md](../deploy.md) mục 5.
- Chi nhánh (`/companies/me/branches/**`): công ty lấy từ `userId` trong JWT qua bảng `company_hr` (không đọc claim `companyId` hay `companyId`/`status` trong body khi tạo; chi nhánh mới luôn `ACTIVE`). `name` (bắt buộc, tối đa 255 ký tự, duy nhất trong cùng công ty không phân biệt hoa thường), `city` (bắt buộc, tối đa 100 ký tự), `address` (bắt buộc, tối đa 255 ký tự); đổi trạng thái chỉ nhận `ACTIVE` hoặc `INACTIVE`. Chi nhánh thuộc công ty khác và `id` không tồn tại cùng trả 404 `NOT_FOUND`. Khi công ty bị khoá, HR nhận 401 `ACCOUNT_DISABLED` ở tầng HTTP (`HrLockedFilter`; nhánh 403 `COMPANY_LOCKED` trong service chỉ làm lớp phòng thủ thứ hai). Sửa chi nhánh không lan sang `city`/`address` của các JD đã chụp; việc gắn chi nhánh vào JD và các quy tắc kèm theo xem [DN-02 mục 3](DN-02-jobs.md#3-api).

### API nội bộ của identity-service (không qua gateway)

`POST /internal/users` và `DELETE /internal/users/{id}` trên `http://localhost:8081`, header `X-Internal-Key` = `INTERNAL_SERVICE_KEY` (mặc định `dev-internal-key`). Thiếu hoặc sai khoá → 401 `INVALID_SERVICE_KEY`. Gateway **không** định tuyến `/internal/**` nên trình duyệt không chạm tới được. Chi tiết trong tag `internal` của [identity-openapi.yaml](identity-openapi.yaml). Mã lỗi: 409 `EMAIL_EXISTS` (kèm `errors.userId/role/companyId`), 503 `MAIL_UNAVAILABLE` (không gửi được email, user không được tạo).

## 4. Luồng tạo tài khoản HR

```text
STAFF ──POST /staff/companies/{id}/hr-accounts──▶ company-service
   company-service: kiểm tra công ty tồn tại và không LOCKED
   company-service ──POST /internal/users (X-Internal-Key)──▶ identity-service
       identity: tạo user HR (mật khẩu tạm ngẫu nhiên, mustChangePassword=true), gửi email tới MailHog
       (gửi email lỗi → rollback, trả 503 MAIL_UNAVAILABLE, không để lại user)
   company-service: ghi company_hr(user_id, company_id) trong transaction ngắn giữ khoá dòng công ty,
       kiểm lại LOCKED trước khi ghi (DN-07; công ty vừa bị khoá → 403 COMPANY_LOCKED, xoá user vừa tạo)
       ghi lỗi → gọi DELETE /internal/users/{id} để hoàn tác
HR nhận email → đăng nhập → bị chuyển /change-password → đổi mật khẩu → vào /hr/company
```

- Mật khẩu tạm chỉ nằm trong email; không đi qua company-service, không xuất hiện trong response hay log.
- Email trùng: identity trả 409 `EMAIL_EXISTS`. Nếu user đó là HR của **đúng công ty này** nhưng chưa có liên kết (lần gọi trước bị timeout giữa chừng) thì company-service nối tiếp và trả 201; còn lại trả 409 `CONFLICT` "Email đã được sử dụng". Nhánh nối tiếp không bao giờ xoá user.
- Không gọi identity được hoặc identity lỗi → 503 `EXTERNAL_UNAVAILABLE`.

## 5. Cách chạy

Cần Docker (MailHog, Postgres), Java 21 + Maven, Node 24. Mỗi lệnh chạy từ gốc repo, mỗi tiến trình dài một terminal.

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog   # Postgres 5432, MailHog http://localhost:8025
(cd mock && npm ci && npm start)                                      # mock LMS :9000
# Cài parent POM + thư viện dùng chung vào ~/.m2 (chạy lại mỗi khi sửa common-core):
mvn -f server/pom.xml -pl services/identity-service,services/company-service,api-gateway -am install -DskipTests
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8081, seed tài khoản mẫu
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"    # :8085, tạo schema company, seed Công ty A/B
mvn -f server/api-gateway/pom.xml spring-boot:run                                                  # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)   # http://localhost:3000
```

Lưu ý:

- Không dùng `-pl <service> -am spring-boot:run`: `-am` chạy `spring-boot:run` trên cả parent POM và thư viện dùng chung, Maven báo `Unable to find a suitable main class`. Vì vậy phải `install` trước rồi chạy riêng từng service.
- Trên PowerShell phải đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy; nếu không, PowerShell tách tham số tại dấu chấm và Maven báo `Unknown lifecycle phase ".run.profiles=dev"`.
- Máy đã có PostgreSQL chạy sẵn ở cổng 5432 thì container `postgres` của Compose sẽ trùng cổng. Khi đó bỏ `postgres` khỏi lệnh `docker compose`, dùng Postgres có sẵn: tạo database `rikkei_jobs` (hoặc tên khác qua `POSTGRES_DB`) và đặt `$env:POSTGRES_USER` / `$env:POSTGRES_PASSWORD` (Bash: `export ...`) trong **mỗi** terminal chạy Java. Sai mật khẩu thì service dừng với `FATAL: password authentication failed for user "postgres"`.

- Chạy identity với profile `dev` **trước hoặc cùng lúc** company-service để các UUID cố định trùng nhau. Nếu DB dev đã seed bằng bản code cũ (user mẫu có id ngẫu nhiên), cần xoá các user `@rikkeijobs.test` rồi chạy lại identity để seed lại với id cố định.
- Muốn dùng DB riêng: `COMPANY_DB_URL`, `COMPANY_DB_USER`, `COMPANY_DB_PASSWORD` (xem `.env.example`). Hai service dùng chung một DB thì company-service vẫn chỉ ghi vào schema `company`.
- Java không tự đọc `.env`; các giá trị mặc định đã khớp Compose. Thư mục logo mặc định `./data/uploads` (tính từ thư mục chạy, đã được `.gitignore` bỏ qua).
- Test backend không cần Postgres: `mvn -f server/pom.xml -B clean test` (H2 `MODE=PostgreSQL`).

Đi các kịch bản bằng [DN-01.http](DN-01.http) (IntelliJ HTTP Client hoặc VS Code REST Client) và giao diện `/hr/company`.

## 6. Dữ liệu mẫu

Chỉ có khi chạy profile `dev` (`DEV_DATA_ENABLED=true`; mặc định tắt). Chạy lại không tạo trùng. UUID cố định, khai báo ở cả identity lẫn company-service (có comment trỏ sang nhau).

| Đối tượng | Giá trị |
| --- | --- |
| Công ty A | id `00000000-0000-0000-0000-0000000000a1`, mã số thuế `0101234567`, 51-200, Hà Nội |
| Công ty B | id `00000000-0000-0000-0000-0000000000b2`, mã số thuế `0109876543210`, 201-1000, Hồ Chí Minh |
| `hr1@rikkeijobs.test` | `…0001-000000000001`, Công ty A, mật khẩu `Test@123` |
| `hr-new@rikkeijobs.test` | `…0001-000000000003`, Công ty A, bắt đổi mật khẩu lần đầu |
| `hr2@rikkeijobs.test` | `…0001-000000000002`, Công ty B, mật khẩu `Test@123` |
| `staff1@rikkeijobs.test` | `…0001-000000000005`, STAFF, đăng nhập qua SSO với `lmsUserId` `lms-st-001` |

Ba chi nhánh của Công ty A (id `00000000-0000-0000-0005-00000000000{1..3}`):

| id | Tên | Thành phố | Địa chỉ | Trạng thái |
| --- | --- | --- | --- | --- |
| `00000000-0000-0000-0005-000000000001` | Trụ sở Hà Nội | Hà Nội | Số 1 Duy Tân, Cầu Giấy, Hà Nội | `ACTIVE` |
| `00000000-0000-0000-0005-000000000002` | Chi nhánh Đà Nẵng | Đà Nẵng | Số 10 Bạch Đằng, Hải Châu, Đà Nẵng | `ACTIVE` |
| `00000000-0000-0000-0005-000000000003` | Chi nhánh Hồ Chí Minh (tạm đóng) | Hồ Chí Minh | Số 25 Nguyễn Huệ, Quận 1, Hồ Chí Minh | `INACTIVE` |

Công ty B và Công ty C không có chi nhánh, dùng để thử đường nhập tay thành phố và địa chỉ. JD mẫu nào gắn chi nhánh nào xem [DN-02 mục 7](DN-02-jobs.md#7-dữ-liệu-mẫu). Với DB dev cũ (seeder không sửa JD hay chi nhánh đã có), làm theo ghi chú "DB dev cũ" ở mục đó.

## 7. Ca kiểm thử và tiêu chí nghiệm thu

| # | Tiêu chí | Cách thử | Kết quả mong đợi | Test tự động |
| --- | --- | --- | --- | --- |
| 1 | Cán bộ tạo công ty và cấp HR; HR nhận mật khẩu tạm và bị buộc đổi | `DN-01.http` mục 1-2, MailHog, rồi đăng nhập HR mới | 201; email ở MailHog; đăng nhập xong bị chuyển `/change-password` | `StaffCompanyApiTest`, `HrAccountApiTest`, `InternalUserApiTest` |
| 2 | Tạo lại cùng email | `DN-01.http` 2c | 409 `CONFLICT` | `HrAccountApiTest` |
| 3 | HR chỉ sửa được công ty của mình | `DN-01.http` mục 3 và `/hr/company` | `PUT /companies/me` kèm id B chỉ đổi A; `PUT /companies/{B}` → 404; hr2 vẫn thấy B nguyên | `MyCompanyApiTest` |
| 4 | Logo ≤ 2 MB, JPG/PNG | `DN-01.http` mục 4 và giao diện | tệp 2 MB + 1 byte → 400 `FILE_TOO_LARGE`; giao diện chặn tệp 3 MB, không gửi request | `CompanyLogoApiTest` |
| 5 | Mã số thuế 10 hoặc 13 chữ số | `DN-01.http` 2d | `12345` → 400, `errors.taxCode` | `StaffCompanyApiTest` |
| 6 | Tài liệu API đầy đủ | mở [company-openapi.yaml](company-openapi.yaml) bằng Swagger Editor/Postman | mở được, có đủ mã lỗi từng endpoint | — |
| 7 | Không tạo được chi nhánh trùng tên trong cùng công ty (không phân biệt hoa thường) | `DN-01.http` 6a, 6e | 409 `CONFLICT` | `BranchApiTest` |
| 8 | HR không sửa hoặc đổi trạng thái chi nhánh của công ty khác | `DN-01.http` 6f | 404 `NOT_FOUND`, chi nhánh của công ty khác giữ nguyên | `BranchApiTest` |

Tên lớp test ở cột cuối là các lớp trong `server/services/company-service/src/test` và `server/services/identity-service/src/test`; chạy toàn bộ bằng `mvn -f server/pom.xml -B clean test`.

## 8. Trạng thái xác minh

Đã chạy trên nhánh `feature/DN-01-company-hr`:

- `mvn -f server/pom.xml -B clean test`: BUILD SUCCESS, không test nào lỗi (H2, không cần Postgres).
- `web/`: `npm run type-check` và `npm run build` thành công (route `/hr/company` có trong kết quả build). `npm run lint`: 1 lỗi và 1 cảnh báo **có sẵn**, không thuộc DN-01: lỗi `react-hooks/set-state-in-effect` ở `web/src/app/components/skills/skill-profile.tsx:101` (HS-01) và cảnh báo ở `postcss.config.mjs`.
- `company-openapi.yaml` và `identity-openapi.yaml`: `postman spec lint <file> --issueType=syntax` báo "No issues found".
- 2026-11-12, chạy toàn luồng theo mục 5 (Postgres và MailHog trong Docker, mock LMS, identity và company-service profile `dev`, gateway, web): đi hết các request trong `DN-01.http` và giao diện, **sáu tiêu chí ở mục 7 đều đạt**:
  - staff1 tạo công ty và HR; MailHog nhận email mật khẩu tạm; HR mới đăng nhập bị chuyển `/change-password`;
  - tạo lại cùng email → 409; mã số thuế sai → 400 `errors.taxCode`;
  - hr1 sửa Công ty A trên `/hr/company` (hai cột); `PUT /companies/{B}` → 404; `PUT /companies/me` kèm id B chỉ đổi A, hr2 vẫn thấy B nguyên vẹn;
  - đổi logo thành công; ảnh trên 2MB bị chặn trên giao diện và 4b trả 400 `FILE_TOO_LARGE`;
  - đăng xuất rồi đăng nhập hr2 trong cùng tab thấy Công ty B; API nội bộ: thiếu khoá → 401 (5a), gọi qua gateway → 404 (5b).

**Ảnh minh chứng** (giao diện sau khi làm lại — DN-05 UI refresh, chụp ngày 2026-11-25; riêng ảnh MailHog giữ từ lần chạy 2026-11-12. Công ty A trên DB dev tên "RikkeiSoft", mã số thuế `0101234567`):

| Tiêu chí | Ảnh | Nội dung |
| --- | --- | --- |
| 1 | ![Tạo công ty](screenshots/DN-01/staff-create-company.png) | staff1 ở `/staff/companies` (thanh ngang cán bộ) mở hộp "Tạo công ty" đã điền đủ thông tin, nút "Tạo công ty" đỏ (gọi `POST /staff/companies` của DN-01) |
| 1 | ![Thêm HR](screenshots/DN-01/staff-add-hr.png) | Trang chi tiết RikkeiSoft (đầu trang công ty có logo, "+ Thêm HR") với hộp "Thêm tài khoản HR" đang điền email và họ tên |
| 1 | ![Email mật khẩu tạm](screenshots/DN-01/mailhog-temp-password.png) | MailHog nhận email "Tài khoản HR Rikkei Jobs của bạn" có mật khẩu tạm và yêu cầu đổi mật khẩu lần đầu |
| 3, 4 | ![Sửa hồ sơ công ty](screenshots/DN-01/hr-company-edit.png) | hr1 ở `/hr/company` trong khung HR: tab "Giới thiệu", chọn logo mới hiện "Hiện tại" / "Ảnh mới" kèm "Dùng ảnh này", thanh lưu báo "Đã lưu lúc 15:29" |

Các ca 409 trùng email, 404 sửa công ty khác và logo quá 2 MB không chụp lại; đã kiểm ở lần chạy 2026-11-12 phía trên và có test tự động ở mục 7.

## 9. Checklist nộp PR

- [x] Nhánh `feature/DN-01-company-hr`, PR **vào `test`**, tiêu đề `[DN-01] Doanh nghiệp: hồ sơ công ty, tài khoản HR` (đã merge, PR #9)
- [x] Có: cách chạy, dữ liệu mẫu, OpenAPI (`company-openapi.yaml`, tag `internal` của `identity-openapi.yaml`), request mẫu
- [x] Đã chạy toàn luồng theo mục 5 trên máy thật (API và giao diện), sáu tiêu chí ở mục 7 đạt (mục 8)
- [x] Tự chạy `npm run lint` và `npm run build` ở `web/` (CI chỉ chạy `type-check`); lỗi lint sẵn có ở `skill-profile.tsx` thuộc HS-01, không thuộc DN-01
- [x] Một bạn trong nhóm review trước, mentor duyệt PR
