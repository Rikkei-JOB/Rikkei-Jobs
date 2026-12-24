# Danh sách lỗi (NT-08)

Lỗi tìm được khi kiểm thử xuyên suốt 7 module và kiểm bảo mật ở NT-08. Mỗi lỗi có bước tái hiện, kết quả mong đợi và thực tế, mức độ, module, người xử lý. Người xử lý được gán theo tác giả chính của mã liên quan (`git log`); đổi người thì sửa trực tiếp ở bảng.

Mức độ:

- **Cao**: lộ dữ liệu cá nhân hoặc vượt quyền được ngay.
- **TB**: lỗ hổng cần thêm điều kiện mới khai thác được, hoặc sai quy ước làm lộ thông tin gián tiếp.
- **Thấp**: sai mã lỗi, lỗi 500 với input bất thường.

Nhóm hồi quy nt08-bug chạy mặc định cùng các test khác. Có thể chạy riêng nhóm này bằng lệnh sau.

```sh
sh scripts/nt08/test-security.sh bugs          # hoặc .\scripts\nt08\test-security.ps1 -Bugs
```


## Tổng hợp

**NT-11 · [PR #89 vào test](https://github.com/Rikkei-JOB/Rikkei-Jobs/pull/89).** Nguyễn Duy Thắng theo dõi 13 lỗi đến khi nhóm duyệt. Đã có bản sửa và kiểm thử hồi quy cho 3/3 lỗi Cao, 6/6 lỗi TB và 4/4 lỗi Thấp. BUG-13 đã có trên `test` trước NT-11. BUG-10 đã có kiểm tra phân công, commit trong bảng bổ sung kiểm thử để xác nhận không ghi phiếu sai. Cột người xử lý giúp đối chiếu với chủ module khi review.

Xem [kết quả chạy lại](api/NT-08/verification-2026-12-22.md) và [ảnh giao diện NT-11](api/NT-11.md). Các bước tái hiện bên dưới mô tả phiên bản trước khi sửa. Kết quả đo tải cũ chỉ dùng làm mốc so sánh.

### Mốc trước khi sửa

Xác minh lại ngày **2026-12-09** trên mã sau merge `test`, kèm sửa xung đột migration company: 11 test tái hiện BUG-01/02/03/04/05/08/09/10/11 vẫn thất bại; BUG-06 và BUG-07 tái hiện trực tiếp trên web/API local; BUG-12 đo 598 ms cho 20 người và 7.078 ms cho 1.000 người. Tại thời điểm đó còn 12 lỗi mở. Bằng chứng và môi trường ở [báo cáo xác minh](api/NT-08/verification-2026-12-09.md).

| Mã | Tiêu đề | Module | Mức độ | Người xử lý | Test tái hiện | Trạng thái |
|---|---|---|---|---|---|---|
| [BUG-01](#bug-01) | Sai vai trò mà body sai nhận 400 thay vì 403 | Nền tảng (common-core), ảnh hưởng company, recruitment | Thấp | Nguyen Duy Thang | `Nt08CompanyKnownBugsTest`, `Nt08RecruitmentKnownBugsTest` | [Đã sửa · d6a6792d](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/d6a6792d283aa6cb049b3365d607e158fce2c745) |
| [BUG-02](#bug-02) | Ứng viên mở đơn của người khác nhận 403 thay vì 404 | Ứng tuyển (recruitment) | TB | vanh251 | `Nt08RecruitmentKnownBugsTest` | [Đã sửa · 9061a062](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/9061a0620424245e90107976f1278e9ec406c1e6) |
| [BUG-03](#bug-03) | `page` rất lớn làm API trả 500 | Nền tảng, ảnh hưởng company, recruitment, identity, profile | Thấp | Nguyen Duy Thang | `Nt08CompanyKnownBugsTest`, `Nt08RecruitmentKnownBugsTest` | [Đã sửa · a72d9eea](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/a72d9eead58a77c2312af080fcb147b8c6fed491) |
| [BUG-04](#bug-04) | Số điện thoại/email trong headline lọt tới HR | Hồ sơ (profile), ảnh hưởng tìm ứng viên, xuất Excel | Cao | TheVinh19 | `Nt08ProfileKnownBugsTest` | [Đã sửa · a6258d82](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/a6258d8212c00dee341d194b2fc8d512a850ca21) |
| [BUG-05](#bug-05) | JWT secret và khoá nội bộ có giá trị mặc định công khai | Nền tảng (cấu hình 8 service) | Cao | Nguyen Duy Thang | `Nt08ConfigKnownBugsTest` | [Đã sửa · bbe58cd0](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/bbe58cd00fb1ddbeb200c376790216915445a480) |
| [BUG-06](#bug-06) | Token để trong localStorage, web không có CSP | Nền tảng (web) | TB | Nguyen Duy Thang | Nt08BrowserSessionTest và kiểm tra trình duyệt | [Đã sửa · 40c8bf0b](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/40c8bf0bc73ef8f0cff620b96c7644e22dc25c17) |
| [BUG-07](#bug-07) | Token cũ vẫn dùng được sau khi tài khoản bị khoá | Nền tảng (common-core), identity | TB | Nguyen Duy Thang | Nt08SessionTest, AdminUserApiTest | [Đã sửa · 2afd0d4b](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/2afd0d4b285652e5db0313cd8fc3255efb91133d) |
| [BUG-08](#bug-08) | Dò được email đã đăng ký qua thông báo khoá đăng nhập | Đăng nhập (identity) | Thấp | yuhd1907 | `Nt08IdentityKnownBugsTest` | [Đã sửa · 4583d198](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/4583d198b8049a38e2cf594dfe04ad20a0ba5724) |
| [BUG-09](#bug-09) | Quên mật khẩu không giới hạn số lần, link cũ không bị huỷ | Đăng nhập (identity) | TB | yuhd1907 | `Nt08IdentityKnownBugsTest` | [Đã sửa · d43ee367](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/d43ee367d03e9e62a237d0f467891809c5617bc4) |
| [BUG-10](#bug-10) | Mentor ghi phiếu đánh giá cho người bất kỳ | Đánh giá (assessment) | TB | yuhd1907 | `Nt08AssessmentKnownBugsTest` | [Đã sửa · fd71d90f](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/fd71d90ffa05b3c2e1aa09a90f46782774da3086) |
| [BUG-11](#bug-11) | Recruitment chậm làm sập cả màn tìm ứng viên, báo sai "Không gửi được lời mời" | Doanh nghiệp (company, DN-03) | TB | yuhd1907 | `Nt08CompanyKnownBugsTest` | [Đã sửa · a5933468](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/a5933468ea56d2a7043d200da2aec547afcb6483) |
| [BUG-12](#bug-12) | Tra quyền mời từng ứng viên một (N+1), chậm theo số người | Ứng tuyển (recruitment, DN-03) | Thấp | yuhd1907 | InternalInvitationApiTest, 7 truy vấn cho 1.000 người | [Đã sửa · 31def553](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/31def553753366a49589758b42602609f054c2e1) |
| [BUG-13](#bug-13) | Trùng migration Flyway V11 sau merge, company-service không khởi động | Doanh nghiệp (company) | Cao | Người thực hiện NT-08 | Khởi động service, bộ NT-08 company | [Đã sửa · ccad31c0](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/ccad31c09551af28799ef4eebf7ed7e696ca503f) |

---

### Lỗi giao diện và kiểm thử phát hiện thêm trong NT-11

Nhóm này theo dõi riêng, ngoài 13 lỗi của NT-08. Nguyễn Duy Thắng phụ trách kiểm tra lại.

| Mã | Tái hiện | Kết quả sau sửa | Commit |
|---|---|---|---|
| UI-01 | Trang HR nhận thống kê thiếu `byStatus` | Hiện dấu gạch thay số liệu thiếu, vẫn thao tác được với danh sách | [e5111edf](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/e5111edf55f7434d6abab29de1bc95bc5a527abd) |
| UI-02 | Trang chủ nhận danh sách công ty sai cấu trúc hoặc lỗi API việc làm | Hiện lỗi và nút Thử lại, có hướng dẫn khi rỗng | [fc7a7751](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/fc7a7751b73b9b1bb0b6da1d288b46d17a979d6a) |
| UI-03 | Đo khung chat khi chuyển hội thoại làm phần tử cũ biến mất | Kiểm tra chiều rộng và độ tràn trên cùng một phần tử ở 360, 834 và 1440 px | [b1312742](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/b131274230f0590e35ff46758d05c5bc1e4b2a9e) |
| UI-04 | Lề ngang của mục việc làm, công ty bị đặt về 0 ở 375 px | Giữ lề ngang của khung trang, chỉ điều chỉnh khoảng cách dọc | [c16b6aa1](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/c16b6aa1c42c36026dfc551d5d16e9799f5a9b1f) |
| UI-05 | Mở Tin tuyển dụng từ menu HR khi có dữ liệu, trang rộng 902 px ở màn hình 360 px | Xếp các cột thành thẻ dưới 640 px. Kiểm tra cả trang và danh sách ở 360, 375 px | [824a24d4](https://github.com/Rikkei-JOB/Rikkei-Jobs/commit/824a24d457df738cc491bb3061809e2e57a6773a) |

<a id="bug-01"></a>
## BUG-01 · Sai vai trò mà body sai nhận 400 thay vì 403

- **Module:** Nền tảng (`common-core`, phân quyền theo phương thức). Gặp ở company-service, recruitment-service, có thể ở mọi service.
- **Mức độ:** Thấp. **Người xử lý:** Nguyen Duy Thang.
- **Bước tái hiện:**
  1. Đăng nhập ứng viên `candidate1` (vai trò `CANDIDATE`).
  2. `POST /api/v1/jobs` với body `{}` (API tạo JD chỉ dành cho HR).
  3. Hoặc HR gọi `POST /api/v1/recruitment/jobs/{jobId}/apply` với body `{}` (API chỉ dành cho ứng viên).
- **Mong đợi:** 403 `FORBIDDEN`. Người không có quyền không cần biết body hợp lệ trông thế nào.
- **Thực tế:** 400 kèm danh sách trường bắt buộc. `@Valid` chạy trước `@PreAuthorize` nên lỗi kiểm dữ liệu đến trước lỗi phân quyền. Kẻ dò có thể đọc lỗi kiểm dữ liệu để biết cấu trúc API mình không được dùng.
- **Gợi ý sửa:** chặn vai trò ở tầng URL trong `SecurityFilterChain` (`requestMatchers(POST, "/jobs").hasRole("HR")`) cho các API ghi, hoặc đưa `@PreAuthorize` lên class và kiểm body bằng `Validator` trong service.
- **Test:** `Nt08CompanyKnownBugsTest.bug01WrongRoleWithInvalidBodyGets403`, `Nt08RecruitmentKnownBugsTest.bug01WrongRoleWithInvalidBodyGets403`.

<a id="bug-02"></a>
## BUG-02 · Ứng viên mở đơn của người khác nhận 403 thay vì 404

- **Module:** Ứng tuyển (`recruitment-service`, `ApplicationServiceImpl.getOwn`, `readSnapshot`, `withdraw`).
- **Mức độ:** TB. **Người xử lý:** vanh251.
- **Bước tái hiện:**
  1. Ứng viên A ứng tuyển một JD, ghi lại `id` đơn.
  2. Đăng nhập ứng viên B, gọi `GET /api/v1/recruitment/me/applications/{id}`, `GET /api/v1/recruitment/applications/{id}/cv`, `POST /api/v1/recruitment/me/applications/{id}/withdraw`.
- **Mong đợi:** 404 cho cả ba, như HR công ty khác đang nhận (quy ước NT-08: dữ liệu của người khác trả 404).
- **Thực tế:** 403 "Bạn không có quyền xem đơn này.". Trả 403 xác nhận `id` có tồn tại, nên ứng viên B dò được đơn có thật. Test UT-01 `ownershipRoleAndPdfPrivacyAreEnforced` đang khoá hành vi 403 này, sửa lỗi thì sửa cả test đó.
- **Gợi ý sửa:** trong `getOwn`, `withdraw`, `readSnapshot` ném `ResourceNotFoundException` khi người gọi không phải chủ đơn.
- **Test:** `Nt08RecruitmentKnownBugsTest.bug02OtherCandidateGets404OnSomeoneElsesApplication`.

<a id="bug-03"></a>
## BUG-03 · `page` rất lớn làm API trả 500

- **Module:** Nền tảng (phân trang). Gặp ở company (`/staff/jobs`, `/staff/companies`, `/companies/me/jobs`), recruitment (`/recruitment/hr/applications`, `/recruitment/me/applications`), và mọi API dùng `PageRequest.of(page - 1, size)` chỉ kiểm `page < 1`.
- **Mức độ:** Thấp. **Người xử lý:** Nguyen Duy Thang (sửa một chỗ dùng chung).
- **Bước tái hiện:** cán bộ gọi `GET /api/v1/staff/jobs?page=999999999&size=100`.
- **Mong đợi:** 400 `BAD_REQUEST` "Phân trang không hợp lệ." (hoặc 200 trang rỗng).
- **Thực tế:** 500 `INTERNAL_ERROR`. Log có `InvalidDataAccessApiUsageException: Page offset exceeds Integer.MAX_VALUE`. Mỗi lần gọi để lại một dòng ERROR trong log, nên log có thể bị làm nhiễu. `PublicJobServiceImpl` đã tự xử lý trường hợp này, các service khác thì chưa.
- **Gợi ý sửa:** thêm hàm dùng chung `PageParams.of(page, size)` trong `common-core`: kiểm `1 ≤ size ≤ 100` và `(long)(page - 1) * size ≤ Integer.MAX_VALUE`, rồi dùng hàm này thay cho các chỗ đang kiểm riêng.
- **Test:** `Nt08CompanyKnownBugsTest.bug03HugePageGets400`, `Nt08RecruitmentKnownBugsTest.bug03HugePageGets400`.

<a id="bug-04"></a>
## BUG-04 · Số điện thoại/email trong headline lọt tới HR

- **Module:** Hồ sơ (`profile-service`, `UpdateCandidateProfileRequest`, `/internal/profiles/public-candidates`). Ảnh hưởng tìm ứng viên, danh sách quan tâm, xuất Excel (DN-03, NT-08).
- **Mức độ:** Cao. **Người xử lý:** TheVinh19.
- **Bước tái hiện:**
  1. Ứng viên công khai hồ sơ, `PUT /api/v1/profiles/me` với `headline = "Java dev, gọi 0987 654 321 hoặc mail leak@example.test"`.
  2. HR mở "Tìm ứng viên" của một JD, hoặc bấm "Xuất Excel".
- **Mong đợi:** HR không nhận được số điện thoại/email trước khi được mở liên hệ. API từ chối headline/họ tên chứa số điện thoại hoặc email (400), hoặc che khi đưa sang company.
- **Thực tế:** lưu thành công. Headline đi nguyên văn vào nguồn ứng viên công khai, nên HR thấy trên thẻ ứng viên và cột "Giới thiệu" của file Excel. Cách này vượt qua toàn bộ cơ chế mở liên hệ của UT-03.
- **Gợi ý sửa:** thêm ràng buộc `@NoContactInfo` (dùng chung regex với `Nt08Security.textLeaks`) cho `fullName`, `headline`, `summary`; đồng thời che ở `PublicCandidateQueryRepository` với dữ liệu đã lưu trước đó.
- **Test:** `Nt08ProfileKnownBugsTest.bug04ContactInFreeTextReachesHrFeed`.

<a id="bug-05"></a>
## BUG-05 · JWT secret và khoá nội bộ có giá trị mặc định công khai

- **Module:** Nền tảng (`application.yml` của 8 service, `.env.example`).
- **Mức độ:** Cao. **Người xử lý:** Nguyen Duy Thang.
- **Bước tái hiện:**
  1. Mở `server/services/*/src/main/resources/application.yml`: `secret: ${JWT_SECRET:your_super_secret_jwt_key_at_least_256_bits_long_rikkei_jobs}`, `service-key: ${INTERNAL_SERVICE_KEY:dev-internal-key}`. `.env.example` cũng dùng đúng hai giá trị này.
  2. Chạy một service mà không đặt `JWT_SECRET`. Ký token `{"sub":"<id>","role":"ADMIN"}` bằng chuỗi trên rồi gọi `GET /api/v1/admin/users`.
- **Mong đợi:** service không khởi động khi thiếu khoá bí mật. Giá trị mặc định (nếu có) chỉ nằm trong profile `dev`.
- **Thực tế:** service chạy bình thường và chấp nhận token ADMIN do bất kỳ ai đọc được repo tự ký. Tương tự, `X-Internal-Key: dev-internal-key` mở được `/internal/**` khi cổng service lộ ra ngoài.
- **Gợi ý sửa:** bỏ giá trị dự phòng trong `application.yml`, chuyển sang `application-dev.yml`. Thêm kiểm khi khởi động trong `JwtUtils`: từ chối secret ngắn hơn 32 byte hoặc trùng giá trị mẫu. Thay giá trị trong `.env.example` bằng `change-me` kèm lệnh sinh khoá.
- **Test:** `Nt08ConfigKnownBugsTest.bug05NoPublicFallbackForSecrets` (quét `application.yml` của mọi service).

<a id="bug-06"></a>
## BUG-06 · Token để trong localStorage, web không có CSP

- **Module:** Nền tảng (web, `use-auth-store.ts`, `next.config`).
- **Mức độ:** TB. **Người xử lý:** Nguyen Duy Thang.
- **Bước tái hiện:**
  1. Đăng nhập bất kỳ, mở DevTools → Application → Local Storage → khoá `rikkei-jobs-auth`: có `token` (JWT sống 8 giờ).
  2. `curl -I http://localhost:3000/` (hoặc tab Network): không có `Content-Security-Policy`, `X-Frame-Options`, `Referrer-Policy`.
- **Mong đợi:** có CSP chặn script lạ và chặn nhúng iframe, để một lỗi XSS (nếu có) không lấy được token.
- **Thực tế:** chưa tìm thấy chỗ nào render HTML thô (không dùng `dangerouslySetInnerHTML`, React tự escape; các trường XSS ở NT-08 đều hiện dạng chữ). Nhưng chỉ cần một lỗi XSS ở thư viện hoặc trang mới là đọc được token trong `localStorage` và dùng nó suốt 8 giờ.
- **Gợi ý sửa:** thêm `headers()` trong `next.config` với `Content-Security-Policy` (`default-src 'self'`, `connect-src` tới API, `frame-ancestors 'none'`), `Referrer-Policy: same-origin`. Về lâu dài chuyển token sang cookie `HttpOnly; Secure; SameSite=Lax`.
- **Test:** thủ công (bước 2).

<a id="bug-07"></a>
## BUG-07 · Token cũ vẫn dùng được sau khi tài khoản bị khoá

- **Module:** Nền tảng (`JwtAuthenticationFilter` của common-core), identity (khoá tài khoản NT-12).
- **Mức độ:** TB. **Người xử lý:** Nguyen Duy Thang.
- **Bước tái hiện:**
  1. Đăng nhập `candidate1`, giữ token.
  2. Admin khoá `candidate1` (`PATCH /api/v1/admin/users/{id}/lock`).
  3. Dùng token cũ gọi `GET /api/v1/profiles/me`, `GET /api/v1/recruitment/me/applications`, `GET /api/v1/me/target`.
- **Mong đợi:** 401 `ACCOUNT_DISABLED` ở mọi service ngay sau khi khoá. Identity và company (với HR, qua `HrLockedFilter`) đã làm đúng.
- **Thực tế:** 200 ở profile, recruitment, learning, assessment, ai cho tới khi token hết hạn (8 giờ). Bộ lọc JWT dùng chung chỉ kiểm chữ ký và hạn, không kiểm trạng thái tài khoản. Đăng xuất cũng không thu hồi token.
- **Gợi ý sửa:** đưa `tokenVersion` (hoặc `lockedAt`) vào claim. Identity tăng version khi khoá hoặc đổi mật khẩu, các service tra version qua Redis (đã có trong stack) với cache ngắn (30–60 giây). Hoặc giảm hạn access token xuống 15 phút và thêm refresh token.
- **Test:** thủ công (các bước trên).

<a id="bug-08"></a>
## BUG-08 · Dò được email đã đăng ký qua thông báo khoá đăng nhập

- **Module:** Đăng nhập (`identity-service`, `LoginServiceImpl.authenticate`).
- **Mức độ:** Thấp. **Người xử lý:** yuhd1907.
- **Bước tái hiện:**
  1. Gọi `POST /api/v1/auth/login` 6 lần với `hr1@rikkeijobs.test` và mật khẩu sai.
  2. Gọi 6 lần với `khong-ton-tai@company.test`.
- **Mong đợi:** cả hai trả cùng mã và cùng thông báo, không đoán được email nào có thật.
- **Thực tế:** email có thật chuyển sang `ACCOUNT_LOCKED` "Tài khoản đang bị khoá…", email không có vẫn `INVALID_CREDENTIALS`. Thử 6 lần mỗi email là biết email nào đã đăng ký (dù thông báo khoá của cán bộ đã được giấu kỹ).
- **Gợi ý sửa:** đếm sai cả với email không tồn tại (theo khoá băm email, lưu Redis), hoặc báo khoá bằng cùng thông báo `INVALID_CREDENTIALS` và chỉ gửi mail cho chủ tài khoản.
- **Test:** `Nt08IdentityKnownBugsTest.bug08LockoutRevealsWhichEmailsExist`.

<a id="bug-09"></a>
## BUG-09 · Quên mật khẩu không giới hạn số lần, link cũ không bị huỷ

- **Module:** Đăng nhập (`identity-service`, `PasswordResetServiceImpl.requestReset`).
- **Mức độ:** TB. **Người xử lý:** yuhd1907.
- **Bước tái hiện:** gọi `POST /api/v1/auth/forgot-password {"email":"hr1@rikkeijobs.test"}` 20 lần liên tiếp, mở MailHog (`http://localhost:8025`).
- **Mong đợi:** chỉ vài thư trong một khoảng thời gian (ví dụ tối đa 3 thư / 15 phút). Link mới làm link cũ hết hiệu lực.
- **Thực tế:** 20 thư, 20 link cùng còn hiệu lực. Có thể dùng để spam hộp thư của HR, và càng nhiều link sống thì càng nhiều cơ hội lộ link.
- **Gợi ý sửa:** giới hạn theo email và IP (Redis), đánh dấu `used_at` cho các token cũ khi phát token mới.
- **Test:** `Nt08IdentityKnownBugsTest.bug09ForgotPasswordIsNotThrottled`.

<a id="bug-10"></a>
## BUG-10 · Mentor ghi phiếu đánh giá cho người bất kỳ

- **Module:** Đánh giá (`assessment-service`, `EvaluationServiceImpl.create`).
- **Mức độ:** TB. **Người xử lý:** yuhd1907.
- **Bước tái hiện:** đăng nhập `mentor1`, `POST /api/v1/evaluations` với `userId` ngẫu nhiên (hoặc id của một HR, hay của ứng viên không thuộc đợt mình hướng dẫn), `context = INTERNSHIP`, `batchId` ngẫu nhiên, điểm 10/100, rồi nộp phiếu.
- **Mong đợi:** 404/422. Chỉ được đánh giá ứng viên có thật, thuộc đợt thực tập hoặc vòng phỏng vấn mình được giao.
- **Thực tế:** 201, nộp được. Phiếu đã nộp hiện trong "Đánh giá" trên hồ sơ ứng viên mà HR xem, nên một mentor có thể hạ điểm bất kỳ ứng viên nào.
- **Gợi ý sửa:** khi tạo phiếu, kiểm `userId` là ứng viên (identity/profile). Với `INTERVIEW`, kiểm mentor là người phỏng vấn của `interviewRoundId` (recruitment `/recruitment/mentor/rounds`). Với `INTERNSHIP`, kiểm phân công theo đợt từ lms-pm.
- **Test:** `Nt08AssessmentKnownBugsTest.bug10MentorCanEvaluateAnyone`.

<a id="bug-11"></a>
## BUG-11 · Recruitment chậm làm sập cả màn tìm ứng viên, báo sai "Không gửi được lời mời"

- **Module:** Doanh nghiệp (`company-service`, `CandidateSourcingServiceImpl.build`, `HttpInvitationClient.invitability`).
- **Mức độ:** TB. **Người xử lý:** yuhd1907.
- **Bước tái hiện:**
  1. Chạy stack, dừng recruitment-service (`docker compose stop recruitment-service`), hoặc để nó phản hồi chậm hơn 5 giây (gặp thật khi kiểm thử tải NT-08 trên máy thiếu RAM).
  2. HR mở "Tìm ứng viên" của một JD.
- **Mong đợi:** danh sách ứng viên vẫn hiện; chỉ nút "Mời" bị tắt kèm ghi chú "Chưa kiểm tra được quyền mời".
- **Thực tế:** 503 `EXTERNAL_UNAVAILABLE` "Không gửi được lời mời, vui lòng thử lại." cho cả tìm kiếm, danh sách quan tâm và xuất Excel. Thông báo sai ngữ cảnh: HR chưa gửi lời mời nào.
- **Gợi ý sửa:** trong `build`, bắt lỗi của `invitability` và trả thẻ với `invitable = false`, `invitableReason = "UNKNOWN"` (web hiện nút "Mời" bị tắt). Câu lỗi riêng cho lúc hỏi quyền mời: "Chưa kiểm tra được quyền mời".
- **Test:** `Nt08CompanyKnownBugsTest.bug11SearchSurvivesRecruitmentOutage`.

<a id="bug-12"></a>
## BUG-12 · Tra quyền mời từng ứng viên một (N+1), chậm theo số người

- **Module:** Ứng tuyển (`recruitment-service`, `InvitationServiceImpl.invitability`, `POST /internal/invitations/invitability`).
- **Mức độ:** Thấp. **Người xử lý:** yuhd1907.
- **Bước tái hiện:**
  1. Chạy stack và seed NT-16.
  2. Gọi `POST /internal/invitations/invitability` (khoá nội bộ) với 1.000 `userIds` của một JD; so với gọi 20 `userIds`.
  3. Hoặc HR xuất Excel 1.000 ứng viên ở bản đầu của NT-08 (hỏi một lần cho cả file).
- **Mong đợi:** thời gian gần như không đổi theo số người (vài truy vấn gom theo `IN (...)`).
- **Thực tế:** đã gom `invited` và `applied`, nhưng mỗi người còn 5 truy vấn riêng: `pendingFor`, `blocks.existsByUserIdAndCompanyId`, `pausedUntil`, `allowedLevels`, `lastCompanyInvite`. 20 người: 1,3–2,2 giây trên máy đo (máy thiếu RAM); 1.000 người: quá 5 giây nên company nhận timeout. Màn tìm (20 người/trang) chưa bị ảnh hưởng nhiều; xuất Excel phải chia lượt 100 người để tránh.
- **Gợi ý sửa:** thêm các truy vấn gom theo danh sách (`findPendingCounts(userIds)`, `findBlockedUserIds(companyId, userIds)`, `findPrefs(userIds)`, `findLastInviteAt(companyId, userIds)`) rồi tra trong `Map`.
- **Test:** thủ công (đo thời gian ở bước 2).

<a id="bug-13"></a>
## BUG-13 · Trùng migration Flyway V11 sau merge

- **Phát hiện ngày:** 2026-12-09, mã gốc `9e37aa5`.
- **Tái hiện:** chạy bộ NT-08 hoặc khởi động company-service từ mã sau merge. Source có `V11__company_branches.sql` và `V11__internship_job_metadata.sql`.
- **Thực tế:** Flyway báo `Found more than one migration with version 11`, ApplicationContext không khởi tạo; 20 test bảo mật company lỗi trước khi chạy assertion.
- **Sửa local:** chuyển metadata thực tập sang `V13__internship_job_metadata.sql`, giữ thứ tự migration chi nhánh `V11`, liên kết JD/chi nhánh `V12`. Database local trước khi sửa mới áp dụng đến `V10`.
- **Xác minh:** build sạch company-service, bộ chính NT-08 đạt 122/122, company đạt 20/20. Company-service khởi động thành công với PostgreSQL local và smoke tìm kiếm/xuất Excel đạt.
- **Trạng thái:** đã sửa trong working tree. Khi đưa sang database đã từng áp dụng một trong hai migration V11, cần đối chiếu lịch sử Flyway của database đó.
