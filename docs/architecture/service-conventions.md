# Quy ước code base cho các service

## 1. Phân công

| Thành phần | Việc |
| --- | --- |
| `identity-service` | Đăng nhập, cấp JWT (NT-01). Cùng dạng lỗi `{code, message}` với các service khác; có thêm `ErrorCode` riêng (`TICKET_EXPIRED`, `ACCOUNT_LOCKED`, `MUST_CHANGE_PASSWORD`...) trong trường `code` |
| `common-core` | `ErrorResponse`, `PageResponse`, exception, `GlobalExceptionHandler`, xác thực JWT, phân quyền theo role |
| Các service nghiệp vụ | Chỉ kiểm tra JWT (không gọi identity), tự viết controller / service / entity |
| `api-gateway` | Định tuyến `/api/v1/<khu>/**` → service, bỏ tiền tố `/api/v1` |

## 2. Cổng và đường dẫn

| Service | Cổng | Controller map ở | Gateway |
| --- | --- | --- | --- |
| identity-service | 8081 | `/auth/**` | `/api/v1/auth/**` |
| profile-service | 8082 | `/profile/**`, `/profiles/**`, `/files`, `/files/**`, `/skills`, `/skills/**`, `/score-weights`, `/me/data-reports`, `/me/data-reports/**`, `/staff/profile-reviews`, `/staff/profiles/**`, `/staff/sync/**`, `/staff/sync-runs/**`, `/staff/external-records/**`, `/admin/skills`, `/admin/skills/**`, `/admin/score-weights`, `/admin/profiles/**`, `/admin/evidences`, `/admin/evidences/**`, `/admin/data-reports`, `/admin/data-reports/**`, `/admin/change-logs`, `/admin/users/*/skills/**`, `/admin/users/*/badges`; `/internal/**` (chỉ gọi thẳng) | `/api/v1/profile/**`, `/api/v1/profiles/**`, `/api/v1/files`, `/api/v1/files/**`, `/api/v1/skills`, `/api/v1/skills/**`, `/api/v1/score-weights`, `/api/v1/me/data-reports`, `/api/v1/me/data-reports/**`, `/api/v1/staff/profile-reviews`, `/api/v1/staff/profiles/**`, `/api/v1/staff/sync/**`, `/api/v1/staff/sync-runs/**`, `/api/v1/staff/external-records/**`, `/api/v1/admin/skills`, `/api/v1/admin/skills/**`, `/api/v1/admin/score-weights`, `/api/v1/admin/profiles/**`, `/api/v1/admin/evidences`, `/api/v1/admin/evidences/**`, `/api/v1/admin/data-reports`, `/api/v1/admin/data-reports/**`, `/api/v1/admin/change-logs`, `/api/v1/admin/users/*/skills/**`, `/api/v1/admin/users/*/badges` |
| recruitment-service | 8083 | `/recruitment/**` | `/api/v1/recruitment/**` |
| learning-service | 8084 | `/learning/**`, `/target-positions`, `/me/target`, `/me/gap-analysis`, `/me/course-suggestions`, `/me/enrollments`, `/me/enrollments/**`, `/me/learning-path`, `/me/learning-path/**`, `/staff/upskilling`, `/staff/upskilling/**` | `/api/v1/learning/**`, `/api/v1/target-positions`, `/api/v1/me/target`, `/api/v1/me/gap-analysis`, `/api/v1/me/course-suggestions`, `/api/v1/me/enrollments`, `/api/v1/me/enrollments/**`, `/api/v1/me/learning-path`, `/api/v1/me/learning-path/**`, `/api/v1/staff/upskilling`, `/api/v1/staff/upskilling/**` |
| company-service | 8085 | `/company/**`, `/companies/**`, `/staff/companies/**`, `/staff/hr-accounts/**`, `/staff/jobs/**`, `/jobs/**`, `/public/jobs/**`, `/public/companies/**`; `/internal/**` (chỉ gọi thẳng) | `/api/v1/company/**`, `/api/v1/companies/**`, `/api/v1/staff/companies/**`, `/api/v1/staff/hr-accounts/**`, `/api/v1/staff/jobs/**`, `/api/v1/jobs/**`, `/api/v1/public/jobs/**`, `/api/v1/public/companies/**` |
| internship-service | 8086 | `/internship/**` | `/api/v1/internship/**` |
| assessment-service | 8087 | `/assessment/**`, `/evaluation-templates[/**]`, `/admin/evaluation-templates[/**]`, `/evaluations[/**]`, `/profiles/*/evaluations`, `/me/self-assessment/**`, `/me/self-assessments`, `/me/skill-comparison` | `/api/v1/assessment/**`, `/api/v1/evaluation-templates[/**]`, `/api/v1/admin/evaluation-templates[/**]`, `/api/v1/evaluations[/**]`, `/api/v1/profiles/*/evaluations`, `/api/v1/me/self-assessment/**`, `/api/v1/me/self-assessments`, `/api/v1/me/skill-comparison` |
| ai-service | 8088 | `/ai/**` | `/api/v1/ai/**` |

Một route của gateway có thể gom nhiều tiền tố (cột cuối của company-service): DN-01 dùng `/companies/**` và `/staff/companies/**` thay vì `/company/**` để đường dẫn đọc tự nhiên (`GET /companies/me`, `POST /staff/companies`); DN-02 thêm `/jobs/**` vào cùng route (`POST /jobs`, `GET /companies/me/jobs`); DN-07/UI-01 thêm `/staff/jobs/**` (duyệt JD của cán bộ) và UI-01 thêm `/public/jobs/**`, `/public/companies/**` (trang việc làm công khai). DT-01 thêm ba tiền tố `/target-positions`, `/me/target`, `/me/gap-analysis` vào route `learning` (vị trí mục tiêu, mục tiêu của ứng viên, phân tích khoảng thiếu). DT-02 thêm `/me/course-suggestions`, `/me/enrollments` và `/me/enrollments/**` (gợi ý khoá học, ghi danh, theo dõi). DT-03 thêm `/me/learning-path` và `/me/learning-path/**` (lộ trình học, lịch sử lộ trình). DT-04 thêm `/staff/upskilling` và `/staff/upskilling/**` (theo dõi đào tạo bổ sung của cán bộ). DG-02 thêm ba đường dẫn `/me/self-assessment/**`, `/me/self-assessments`, `/me/skill-comparison` vào route `assessment`; endpoint nội bộ `/internal/profiles/{userId}/self-scores` của profile-service không có route ở gateway. DG-03 thêm route `profile-admin-user-skills` (`/api/v1/admin/users/*/skills/**`, `/api/v1/admin/users/*/badges`) đứng trước `identity-auth` vì route identity bắt cả `/api/v1/admin/users/**`. Thêm tiền tố mới cho service nào thì sửa predicate `Path=` của route đó trong `server/api-gateway/src/main/resources/application.yml`.

Ví dụ: trình duyệt gọi `GET http://localhost:8080/api/v1/profile/ping`, gateway chuyển thành `GET http://localhost:8082/profile/ping`. Mỗi service có sẵn một `GET /<khu>/ping` (ví dụ [ProfilePingController](../../server/services/profile-service/src/main/java/com/rikkei/jobs/profile/controller/ProfilePingController.java)) để kiểm tra JWT; dùng nó làm mẫu cho controller mới.

## 3. Định dạng trả về

Theo [conventions.md](../conventions.md#2-quy-ước-api-nội-bộ): API nằm dưới `/api/v1`, field `camelCase`, thời gian ISO 8601 có múi giờ.

Thành công: trả **thẳng** đối tượng (không bọc `success`/`data`), ví dụ `{ "service": "profile-service", "userId": "...", "role": "MENTOR" }`.

Danh sách có phân trang (`?page=1&size=20`, `page` bắt đầu từ 1, `size` tối đa 100; dùng `PageResponse.of(page, items)`):

```json
{ "items": [ ], "total": 25, "page": 1, "size": 20 }
```

Lỗi (mọi service dùng chung `ErrorResponse`): hai field bắt buộc `code`, `message`; `errors` chỉ có khi cần chi tiết.

```json
{ "code": "VALIDATION_ERROR", "message": "Dữ liệu không hợp lệ", "errors": { "email": "..." } }
```

| Ném / sự kiện | HTTP | `code` |
| --- | --- | --- |
| `BadRequestException` | 400 | `BAD_REQUEST` |
| `@Valid` không đạt | 400 | `VALIDATION_ERROR` |
| không có / sai JWT | 401 | `UNAUTHORIZED` |
| `ForbiddenException`, sai role | 403 | `FORBIDDEN` |
| `ResourceNotFoundException` | 404 | `NOT_FOUND` |
| `ConflictException`, vi phạm ràng buộc DB | 409 | `CONFLICT` |
| đường dẫn không có controller | 404 | `NOT_FOUND` |
| sai phương thức HTTP | 405 | `METHOD_NOT_ALLOWED` |
| sai `Content-Type` | 415 | `UNSUPPORTED_MEDIA_TYPE` |
| thiếu phần multipart bắt buộc | 400 | `VALIDATION_ERROR` |
| lỗi không lường trước | 500 | `INTERNAL_ERROR` (chỉ log, không lộ nội dung lỗi cho client) |

Lỗi không lường trước trả 500 (không gộp vào 400 để khỏi che lỗi code). Cột thời gian của identity dùng `Instant` vì cột là `timestamptz` và cần so sánh thời điểm khoá tài khoản chính xác. Ba dòng 404/405/415 do `GlobalExceptionHandler` của `common-core` xử lý nên mọi service đều trả đúng dạng `{code, message}` (trước đây các trường hợp này bị ném lại cho cơ chế mặc định của Spring, chuyển tiếp sang `/error` vốn không nằm trong `permitAll` và không chạy lại bộ lọc JWT, nên client nhận 401 hoặc một thân lỗi mặc định thay vì `{code, message}`). Service có mã lỗi riêng thì thêm enum và `@RestControllerAdvice` của chính nó, ví dụ company-service (`CompanyErrorCode`): `COMPANY_LOCKED` → 403, `FILE_TOO_LARGE` và `INVALID_FILE_TYPE` → 400, `EXTERNAL_UNAVAILABLE` → 503, `JOB_NOT_EDITABLE` (sửa JD đang chờ duyệt hoặc đã đóng) và `INVALID_JOB_STATUS` (gửi duyệt/đóng JD sai trạng thái) → 409 (DN-02), `JOB_EXPIRED` (cán bộ duyệt JD đã quá hạn nộp) → 409 (DN-07). Lỗi quy tắc nghiệp vụ có chi tiết từng trường (ví dụ điều kiện gửi duyệt JD) dùng `VALIDATION_ERROR` 400, message "Dữ liệu không hợp lệ", `errors` là map field → thông báo, giống lỗi `@Valid`. Mã `ACCOUNT_DISABLED` ("Tài khoản đã bị khoá", HR bị cán bộ khoá, DN-05; "Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng" khi công ty của HR bị khoá, DN-07): đăng nhập/SSO trả **403**, còn bộ lọc JWT của identity và `HrLockedFilter` của company-service trả **401** (token còn hạn nhưng tài khoản đã khoá). Identity có thêm `EMAIL_EXISTS` → 409 và `MAIL_UNAVAILABLE` → 503 (API nội bộ), `INVALID_SERVICE_KEY` → 401. Lỗi riêng của identity (`ACCOUNT_LOCKED` → 429, `MUST_CHANGE_PASSWORD` → 403, `TICKET_*` → 401...) vẫn giữ hình dạng `{code, message}`.

## 4. Xác thực và phân quyền

- Mọi endpoint cần JWT, trừ `/actuator/health`, `/actuator/info`, `/actuator/prometheus` và các endpoint công khai do service tự khai báo (company-service: ảnh logo `GET /companies/logos/**`, trang việc làm công khai `GET /public/jobs[/{id}]`, `GET /public/companies[/{id}]` từ UI-01).
- JWT do identity-service cấp, HS256, claims: `sub` (userId), `role`, `companyId`, và `mustChangePassword` (chỉ khi `true`). Mọi service phải dùng chung `JWT_SECRET`. Token có `mustChangePassword` bị `JwtAuthenticationFilter` chặn với 403 `MUST_CHANGE_PASSWORD` trước khi vào controller; service không cần tự kiểm tra.
- Lấy người gọi: `@AuthenticationPrincipal AuthPrincipal principal` (có `getUserId()`, `getRole()`, `getCompanyId()`).
- Phân quyền theo role bằng `@PreAuthorize` trên từng method controller, kiểm ở API, không chỉ ẩn trên giao diện. Sai vai trò → 403 `FORBIDDEN`:

```java
@PreAuthorize(Roles.HR)                // hasRole('HR')
@PreAuthorize(Roles.STAFF_OR_ADMIN)    // STAFF hoặc ADMIN
@PreAuthorize(Roles.HR_STAFF_ADMIN)    // HR, STAFF hoặc ADMIN
@PreAuthorize("hasAnyRole('MENTOR','ADMIN')")
```

- Quyền theo dữ liệu kiểm trong service bằng `OwnershipGuard` (common-core): HR chỉ dữ liệu có `company_id` của mình, ứng viên chỉ dữ liệu của mình, STAFF/ADMIN thấy tất cả. Dữ liệu của người khác trả **404 `NOT_FOUND`**, giống hệt khi id không tồn tại (không trả 403, tránh dò id):

```java
OwnershipGuard.requireCompany(principal, job.getCompanyId(), "Không tìm thấy JD");   // HR
OwnershipGuard.requireOwner(principal, cv.getCandidateId(), "Không tìm thấy CV");     // ứng viên
```

  Lấy `companyId`/`userId` từ `AuthPrincipal`, không từ request. Mẫu đầy đủ: `CompanyController` / `CompanyServiceImpl.getCompany` của company-service (HR thuộc công ty nào lấy từ bảng `company_hr`). Ma trận quyền theo tính năng ở [NT-01-authentication.md](../api/NT-01-authentication.md); khung phân quyền ở [NT-02-phan-quyen.md](../api/NT-02-phan-quyen.md).
- Tài liệu API sinh từ code (springdoc) tại `/<khu>/api-docs`, xem gộp ở Swagger UI `http://localhost:8080/api/docs`. Ghi vai trò được gọi và các mã lỗi bằng `@Operation`, `@ApiResponse`.
- **Chặn HR bị cán bộ khoá (DN-05) hoặc thuộc công ty bị khoá (DN-07).** Token HR còn hạn vẫn bị từ chối khi HR bị khoá riêng (`locked_at` khác null) hoặc công ty của HR đang `LOCKED`: identity-service kiểm DB trong `IdentityJwtAuthenticationFilter` (`users.locked_at` hoặc `users.company_locked_at`, `User.isLoginBlocked()`), company-service kiểm trong `HrLockedFilter` bằng một truy vấn join `company_hr`–`companies` (`company_hr.locked_at` hoặc `companies.status = LOCKED`), recruitment-service hỏi trạng thái hiện hành qua `POST /internal/users/lookup` của identity (`status = LOCKED` gồm cả khoá theo công ty). Ba service trả 401 `ACCOUNT_DISABLED`; recruitment trả 503 nếu không xác thực được trạng thái. HR của công ty bị khoá mất **mọi** quyền ở company-service, kể cả đọc (các nhánh 403 `COMPANY_LOCKED` của HR còn giữ làm lớp phòng thủ thứ hai). Service khác có API cho HR cũng phải thêm kiểm tra tương tự để token cũ không dùng được tới khi hết hạn (8 giờ).
- Endpoint công khai không cần token (ví dụ company-service phục vụ ảnh logo cho thẻ `img`, `GET /companies/logos/**`, và trang việc làm `GET /public/jobs`, `/public/jobs/*`, `/public/companies`, `/public/companies/*` của UI-01) phải khai báo trong `SecurityFilterChain` riêng của service đó; chain mặc định chỉ mở các đường `/actuator`. Đặt mẫu thật hẹp (`/public/jobs/*` chỉ khớp một đoạn). Trên đường `permitAll`, token thiếu hoặc sai vẫn qua (khách xem được), còn token hợp lệ vẫn chạy đủ các bộ lọc (token `mustChangePassword` → 403, HR bị khoá → 401).
- Một service cần luật bảo mật riêng thì khai báo bean `SecurityFilterChain` của chính nó, bean mặc định của `common-core` sẽ nhường chỗ.

## 5. Cấu trúc mỗi service

```text
com.rikkei.jobs.<service>/
  controller/   REST, nhận DTO, trả thẳng DTO response (hoặc ResponseEntity khi cần đặt status), @PreAuthorize trên từng method
  service/      interface + impl/ (logic nghiệp vụ, @Transactional)
  repository/   Spring Data JPA (@Repository)
  entity/       JPA entity (@Getter @Setter @NoArgsConstructor @AllArgsConstructor, @Column ghi rõ name/length/nullable)
  dto/          request/ (@Data + jakarta.validation, message tiếng Việt) và response/ (@Data @Builder)
  mapper/       entity <-> DTO (@Component, viết tay)
  client/       gọi service khác (RestClient)
  config/       exception riêng (kế thừa RuntimeException) và cấu hình riêng của service
  util/         hằng số, hàm tiện ích
```

Thêm một chức năng:

1. Entity + migration (`src/main/resources/db/migration/V001__<mô_tả>.sql`, `V002__`...; thêm `flyway-core` và `flyway-database-postgresql` vào pom, và đặt schema riêng cho service như company-service, xem [ERD](../database/erd.md)). Cập nhật ERD.
2. Repository, DTO request/response, mapper.
3. Interface service + impl, ném `ResourceNotFoundException`, `BadRequestException`, `ConflictException`, `ForbiddenException` của `common-core` khi vi phạm nghiệp vụ.
4. Controller trả thẳng DTO, gắn `@PreAuthorize` và `@Operation`; kiểm sở hữu bằng `OwnershipGuard`.
5. Test, mỗi vai trò ít nhất 1 ca được phép + 1 ca bị chặn (mẫu: `CompanyAuthorizationTest`; sinh token bằng `JwtUtils.generateJwtToken(userId, role, companyId)`).

## 6. Cơ sở dữ liệu và API nội bộ

**Hai người cùng thêm migration vào một service.** Chuyện này xảy ra liên tục vì mỗi người làm một task trên một nhánh riêng rồi merge vào `test`. Hai tình huống hay gặp:

- Nhánh A và nhánh B cùng chọn số `V6`. Người merge sau **đổi số của mình lên** (ví dụ `V7`), không đổi số của người đã merge trước.
- Bạn chạy nhánh A (có `V6`), rồi chuyển sang nhánh B (không có `V6`). DB dev của bạn giữ lại `V6` và Flyway từ chối khởi động.

Cấu hình đã xử lý sẵn cả hai, không cần ai thao tác tay:

| Thiết lập | Ở đâu | Vì sao |
| --- | --- | --- |
| `spring.flyway.out-of-order: true` | `application.yml` của identity, profile, company, recruitment | Nhánh merge sau mang số nhỏ hơn vẫn chạy được trên DB đã có số lớn hơn. Đặt `FLYWAY_OUT_OF_ORDER=false` nếu môi trường cần chặt |
| `spring.flyway.ignore-migration-patterns: "*:missing"` | **chỉ** `application-dev.yml` | Đổi qua lại giữa các nhánh không làm hỏng DB dev. Production không đặt: ở đó một migration biến mất là dấu hiệu thật sự đáng lo |

Các migration của dự án đều độc lập (mỗi cái thêm bảng mới), nên thứ tự áp dụng không quan trọng. Nếu bạn viết một migration **phụ thuộc** vào migration của người khác (sửa bảng họ vừa tạo), đừng dựa vào `out-of-order` — nói với nhóm và chốt thứ tự merge.

DB test dùng chung `rikkei_jobs_test` sống lâu trên máy nên cũng dính tình huống thứ hai. Nó là DB dùng một lần, tạo lại là xong:

```powershell
docker exec rikkei-postgres psql -U postgres -c "DROP DATABASE IF EXISTS rikkei_jobs_test" -c "CREATE DATABASE rikkei_jobs_test"
```

**Schema riêng cho mỗi service dùng Flyway.** Service mới dùng Postgres tạo schema theo tên của mình, đặt `spring.jpa.properties.hibernate.default_schema` và `spring.flyway.schemas`/`default-schema` cùng giá trị, ví dụ company-service: biến `COMPANY_DB_SCHEMA` (mặc định `company`). Flyway tự tạo schema và chạy `V1__...sql` trong đó, nên câu SQL migration không ghi tên schema và chỉ dùng cú pháp chạy được cả trên PostgreSQL lẫn H2 `MODE=PostgreSQL` (test dùng H2). Các service có thể dùng chung một DB nhưng không đọc bảng của nhau; tham chiếu sang service khác chỉ bằng ID (ví dụ `company_hr.user_id` là `users.id` của identity, không có khoá ngoại chéo schema).

**API nội bộ giữa service (`/internal/**`).** Dành cho service gọi service (company-service → identity-service; recruitment-service → company-service `GET /internal/jobs/{jobId}/application-context` từ DN-02), không dành cho trình duyệt:

- Gateway **không** có route cho `/internal/**`; chỉ gọi thẳng cổng của service (identity: `http://localhost:8081/internal/...`, company: `http://localhost:8085/internal/...`).
- Bảo vệ bằng header `X-Internal-Key` so với biến `INTERNAL_SERVICE_KEY` (mặc định `dev-internal-key`, hai bên phải giống nhau). Thiếu hoặc sai → 401 `INVALID_SERVICE_KEY`; khoá cấu hình rỗng thì từ chối tất cả. Bên nhận có filter riêng cho `/internal/**` đặt trước bộ lọc JWT và `permitAll` đường này trong `SecurityFilterChain` của mình (JWT không thay được khoá); mẫu: `InternalKeyFilter` + `CompanySecurityConfig` của company-service.
- Bên gọi dùng một lớp trong `client/` (RestClient + `JdkClientHttpRequestFactory`) tự gắn khoá, địa chỉ lấy từ `IDENTITY_SERVICE_URL`. Khoá không bao giờ đưa ra frontend.
- **Không gọi HTTP trong transaction đang mở** (DN-05: tạo HR, khoá riêng HR gọi identity trước, ghi DB sau). **Ngoại lệ có chủ đích: khoá / mở khoá công ty (DN-07, `CompanyLockServiceImpl`).** Trạng thái công ty và cờ khoá theo công ty của HR phải đổi cùng nhau, nên company-service đọc công ty bằng khoá dòng (`SELECT … FOR UPDATE`), ghi `companies.status` và `company_actions`, rồi gọi identity `POST /internal/users/company-lock` theo lô ≤ 100 **trước khi commit**. identity lỗi → 503, rollback, không đổi gì; lô đã gửi được gọi bù chiều ngược; commit lỗi sau khi identity đã nhận thì gọi bù trong `TransactionSynchronization.afterCompletion`; gọi bù lỗi chỉ ghi log ERROR (cần sửa tay). Việc ghi `company_hr` khi tạo HR (DN-01) cũng lấy cùng khoá dòng công ty và kiểm lại `LOCKED`, để HR mới không lọt vào giữa lúc khoá. Chỉ dùng cách này khi thật cần hai bên đổi cùng nhau; giữ transaction ngắn.
- **Hai API nội bộ của DN-06** (company-service gọi để tính điểm khớp, xem [DN-06](../api/DN-06-job-match.md)): profile-service `GET /internal/profiles/{userId}/verified-skills` (chỉ các dòng có `verified_score`) và recruitment-service `GET /internal/applications/exists?jobId=&userId=` (`{applied}`). Hai API này **không** dùng chuỗi `InternalKeyFilter` riêng mà theo mẫu `/internal/profiles/{id}/phone`: người gọi gửi `X-Internal-Key` **và chuyển tiếp nguyên `Authorization` của người dùng**; endpoint có `@PreAuthorize` (profile: `isAuthenticated()`; recruitment: `hasAnyRole('HR','STAFF')`), còn khoá được so trong controller bằng `MessageDigest.isEqual`, khoá cấu hình rỗng từ chối tất cả. Khoá cần đặt giống nhau (`INTERNAL_SERVICE_KEY`) ở company, profile và recruitment; recruitment đọc `RECRUITMENT_INTERNAL_SERVICE_KEY` rồi mới `INTERNAL_SERVICE_KEY`.
- **API nội bộ của DT-02** (learning-service gọi để ghi bằng chứng khoá học LMS, xem [dt02-openapi.yaml](../api/dt02-openapi.yaml) và [hs01-openapi.yaml](../api/hs01-openapi.yaml)): profile-service `POST /internal/profiles/{userId}/lms-course-evidence`, gửi `X-Internal-Key` bằng `INTERNAL_SERVICE_KEY` (không chuyển tiếp JWT vì job hằng ngày không có JWT của ứng viên). Đường này `permitAll` đúng một mẫu `POST /internal/profiles/*/lms-course-evidence` trong `ProfileSecurityConfig` (không mở cả `/internal/**`) và controller tự kiểm khoá bằng `MessageDigest.isEqual`; khoá cấu hình rỗng từ chối tất cả. Sai hoặc thiếu khoá trả 401 `UNAUTHORIZED` (khác `INVALID_SERVICE_KEY` của các API nội bộ khác ở trên). Khoá cần đặt giống nhau ở learning và profile.
- **API nội bộ của DG-03** (profile-service gọi để tính chỉ số năng lực chung `GET /profiles/{userId}/composite`): learning-service `GET /internal/users/{userId}/target-skills`, gửi `X-Internal-Key` bằng `INTERNAL_SERVICE_KEY` (không chuyển tiếp JWT vì người xem hồ sơ công khai không có token của chủ hồ sơ). Đường này `permitAll` đúng một mẫu `GET /internal/users/*/target-skills` trong `LearningSecurityConfig` (không mở cả `/internal/**`), controller tự kiểm khoá bằng `MessageDigest.isEqual`; khoá cấu hình rỗng từ chối tất cả; sai hoặc thiếu khoá trả 401 `UNAUTHORIZED`. Gateway không có route cho đường này. Phản hồi `{targetType, targetName, skillIds}`: `targetType` là `POSITION`, `JOB` hoặc `null` (chưa chọn mục tiêu); `JOB` không kèm tên và kỹ năng (JD đổi theo từng tin); `POSITION` kèm tên và `skillIds`. profile-service đọc địa chỉ qua `LEARNING_SERVICE_URL` (`app.profile.learning-base-url`, mặc định `http://localhost:8084`), timeout kết nối 1 giây và đọc 2 giây; learning lỗi thì chỉ số chung trả `unavailable = true`, trang hồ sơ vẫn hiện. Khoá cần đặt giống nhau ở learning và profile.

## 7. Tác vụ định kỳ

Dùng `@Scheduled` của Spring (một instance, không khoá phân tán) và bật `@EnableScheduling` trong một lớp `config/` của service. Mỗi tác vụ có cờ bật/tắt (mặc định bật, test đặt `false` rồi gọi thẳng phương thức), cron kèm `zone = "Asia/Ho_Chi_Minh"`, chạy lại nhiều lần không sai (idempotent) và ghi log INFO kết quả. Hiện có:

| Service | Lớp | Lịch | Cờ | Việc |
| --- | --- | --- | --- | --- |
| company-service | `JobAutoCloseScheduler` | 00:05 hằng ngày (`0 5 0 * * *`) | `app.jobs.auto-close.enabled` (`JOB_AUTO_CLOSE_ENABLED`, mặc định `true`) | Một câu `UPDATE` đóng mọi JD `APPROVED` có hạn nộp trước hôm nay; tăng `version`, đặt `updated_at`, không đổi `reviewed_*`, không ghi `company_actions` (DN-07) |
| profile-service | `NightlySyncJob` | `SYNC_NIGHTLY_CRON` (mặc định 01:00) | `SYNC_NIGHTLY_CRON=-` để tắt | đồng bộ đêm, xem [NT-05](../api/NT-05-dong-bo-du-lieu.md) |
| learning-service | `EnrollmentRefreshJob` | `LEARNING_REFRESH_CRON` (`app.learning.refresh-cron`, mặc định `0 0 2 * * *`, tức 02:00 hằng ngày) | `LEARNING_REFRESH_ENABLED` (`app.learning.refresh-enabled`; `application.yml` đặt mặc định `true`, profile test `h2` đặt `false`) | Đồng bộ tiến độ các ghi danh đang mở từ LMS và ghi bù bằng chứng sang profile-service. Idempotent nhờ `sourceRef = "DT02:" + id` ổn định (ghi lại cùng `sourceRef` thì cập nhật, không tạo mới); lỗi của một người dùng chỉ ghi log rồi đi tiếp; giả định một bản chạy (chưa có khoá phân tán); múi giờ `Asia/Ho_Chi_Minh` (DT-02) |

recruitment-service còn có các worker outbox email và job nhắc lịch phỏng vấn riêng (UT-01, UT-02, UT-06), xem tài liệu của từng task.

## 8. Cấu hình

Mỗi service đọc `JWT_SECRET` (khoá HS256, ≥ 32 byte), cổng `<TÊN>_SERVICE_PORT`, DB `<TÊN>_DB_URL/_USER/_PASSWORD` hoặc `POSTGRES_*`. Biến môi trường mẫu nằm ở `.env.example`. company-service thêm: `INTERNAL_SERVICE_KEY` (khoá gửi sang identity và cũng là khoá nhận ở `/internal/**` của chính nó), `IDENTITY_SERVICE_URL`, `PROFILE_SERVICE_URL` (`app.profile.base-url`, mặc định `http://localhost:8082`; DN-02 gọi `GET /skills` để kiểm danh mục kỹ năng của JD, chuyển tiếp JWT của HR), `RECRUITMENT_SERVICE_URL` (`app.recruitment.base-url`, mặc định `http://localhost:8083`; DN-06 gọi `GET /internal/applications/exists` để kiểm HR chỉ xem điểm khớp của ứng viên đã ứng tuyển), `COMPANY_UPLOAD_DIR` (thư mục lưu logo, mặc định `./data/uploads`), `COMPANY_DB_SCHEMA`, `DEV_DATA_ENABLED` (seed dữ liệu mẫu, chỉ bật bằng profile `dev`), `JOB_AUTO_CLOSE_ENABLED` (`app.jobs.auto-close.enabled`, mặc định `true`; tắt job tự đóng JD quá hạn của DN-07).

## 9. Chưa làm

- Ngoài identity-service (NT-01, DN-05), company-service (DN-01, DN-05, DN-02) và profile-service (HS-01), các service khác chưa có entity, migration nào. `ddl-auto: validate` sẽ báo lỗi ngay khi có entity mà chưa có migration.


## TT-02 — điều phối thực tập

recruitment-service sở hữu placement và route `/staff/internship-demands`, `/staff/internship-batches`, `/staff/internship-placements` cùng `/companies/me/interns`. Route interns cụ thể nằm trước route company `/companies/**`. company-service cung cấp metadata JD; profile-service cung cấp snapshot tiến độ theo cặp user/batch. [Hợp đồng nội bộ](../api/tt02-internal-openapi.yaml) dùng X-Internal-Key, không được gateway định tuyến.
