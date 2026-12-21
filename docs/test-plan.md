# Kế hoạch kiểm thử xuyên suốt (NT-08)

Kịch bản kiểm thử cho 5 vai trò, đi qua đủ 7 module: đăng nhập và tài khoản (identity), hồ sơ (profile), doanh nghiệp và JD (company), ứng tuyển và liên hệ (recruitment), đánh giá (assessment), định hướng nghề nghiệp (learning), AI (ai). Mỗi bước ghi rõ kết quả mong đợi, cách kiểm và kết quả lần chạy gần nhất.

## 1. Cách chạy

| Loại | Lệnh | Cần |
|---|---|---|
| Kiểm thử tự động (bảo mật, phân quyền, lộ liên hệ, ràng buộc DB) | `sh scripts/nt08/test-security.sh` (Windows: `.\scripts\nt08\test-security.ps1`) | JDK 21, Maven, Docker |
| Kiểm theo vai trò trên stack thật | `powershell -ExecutionPolicy Bypass -File scripts\nt08\smoke-roles.ps1` | Stack chạy (`docker compose up -d --wait`), seed NT-16 |
| Kiểm thử tải | xem [load-report.md](api/NT-08/load-report.md) | Stack, seed NT-16, Docker (image `grafana/k6`) |
| Lỗi đã biết | `sh scripts/nt08/test-security.sh bugs` | như dòng đầu |

Tài khoản mẫu (profile `dev`): ứng viên `lms-sv-001`, cán bộ `lms-st-001`, mentor `lms-mt-001`, quản trị `lms-ad-001` đăng nhập qua tab "Qua LMS"; HR `hr1@rikkeijobs.test` (công ty A), `hr2@rikkeijobs.test` (công ty B), mật khẩu `Test@123`. Dữ liệu tải lấy từ seed NT-16: 1.000 ứng viên công khai, 50 JD của công ty A (`scripts/nt16/seed.sql`).

Cột **Cách kiểm**:

- **TĐ**: test tự động trong bộ `nt08` (tên lớp ở cuối mỗi bảng).
- **Smoke**: bước tương ứng trong `smoke-roles.ps1`, chạy trên stack thật.
- **Tay**: kiểm trên giao diện.

Cột **Kết quả**: Đạt / Không đạt (kèm mã lỗi trong [bugs.md](bugs.md)).

**NT-11 · 22/12/2026.** [Kết quả chạy lại](api/NT-08/verification-2026-12-22.md) gồm 139 ca NT-08 và một lượt 80 ca liên quan có phần trùng. [Bảng lỗi](bugs.md) dẫn đến từng commit. Xem [các màn đã kiểm tra ở 375 và 1366 px](api/NT-11.md). Các kết quả smoke, kiểm tay và tải giữ nguyên thời điểm ghi nhận. Chưa đo lại p95 trên bộ dữ liệu NT-16.

**Lần chạy ngày 2026-12-04, nhánh `feature/NT-08-kiem-thu-xuyen-suot-bao-mat` (mốc đối chiếu):**

- TĐ: 122/122 đạt.
- Smoke: 39/40 đạt; không đạt S10 ([BUG-03](bugs.md#bug-03)). Chạy hai đợt vì Docker Desktop của máy đo chỉ có 3,5 GB RAM, không đủ cho cả 8 service cùng lúc:
  - đợt 1: identity, profile, company, recruitment, gateway → các bước C, H, S, M1, M8, M9, A1, A2, A9, T;
  - đợt 2: identity, assessment, learning, ai, gateway → M2, M7, A5, A6, A8.
- Tay:
  - H4 đã kiểm trên giao diện (ảnh ở [NT-08 §3.1](api/NT-08-kiem-thu.md#31-ảnh-chụp-và-dữ-liệu-mẫu)).
  - C4, H10: người kiểm thử xác nhận đạt trên giao diện ngày 2026-12-09. Frontend chạy từ commit `9e37aa5`; backend ở thời điểm kiểm tay dùng Docker image có sẵn.
  - A4, X4 làm theo bước tái hiện của BUG-07, BUG-06.

### Cập nhật ngày 2026-12-09 sau merge `test`

Đã build toàn bộ backend, xử lý xung đột migration company `V11` bằng cách chuyển metadata thực tập sang `V13`, và chạy lại bộ chính: **122/122 đạt**, không bỏ qua test. Nhóm `nt08-bug` có **11 assertion thất bại**, tái hiện các lỗi đã biết. Kết quả theo lớp và từng assertion nằm trong [báo cáo xác minh](api/NT-08/verification-2026-12-09.md).

Smoke Core: **34 đạt, 1 không đạt** ở S10; Extended: **7/7 đạt**. Tổng 41/42 kiểm tra đạt, tương ứng **39/40 kiểm tra duy nhất** sau khi loại hai lần kiểm đăng nhập mentor/admin được lặp ở Extended. Đã thực hiện đủ hai đợt cho 5 vai trò. Quét file Excel 1.000 ứng viên: 0 liên hệ, 0 ô công thức. BUG-06 vẫn thiếu header bảo mật trên web. BUG-07 tái hiện bằng token cũ đọc hồ sơ sau khi khóa tài khoản; tài khoản mẫu đã được mở khóa lại.

Tải 20 VU: 666 lượt tìm, 30 lỗi, p95 **5.561,3 ms**. Tải 5 VU: 812 lượt tìm, 0 lỗi, p95 **1.009,3 ms**. Cả hai lượt chưa đạt ngưỡng p95 < 1 giây. Không phát hiện liên hệ trong các phản hồi tìm kiếm thành công. Chi tiết môi trường và số liệu gốc ở [báo cáo tải](api/NT-08/load-report.md).

## 2. Ứng viên (`CANDIDATE`)

| # | Bước | Mong đợi | Cách kiểm | Kết quả |
|---|---|---|---|---|
| C1 | Đăng nhập qua LMS bằng `lms-sv-001` | Vào `/candidate`, `/auth/me` trả `role = CANDIDATE` | Smoke | Đạt |
| C2 | Mở hồ sơ, sửa thông tin cá nhân, lưu | 200; chính mình thấy email, số điện thoại của mình | Smoke, TĐ | Đạt |
| C3 | Tải tệp `.exe` đổi đuôi thành `.pdf`; tải ảnh làm CV; tải tệp lớn hơn 5MB | 400 `INVALID_FILE_TYPE`, 400, 413 `FILE_TOO_LARGE`; không lưu tệp | TĐ | Đạt |
| C4 | Nhập `<script>alert(1)</script><img src=x onerror=…>` vào ghi chú học vấn | Lưu nguyên văn, API trả JSON + `nosniff`, giao diện hiện dạng chữ, không chạy script | TĐ, Tay | Đạt; người kiểm thử xác nhận giao diện ngày 2026-12-09 |
| C5 | Ghi số điện thoại/email vào headline hồ sơ công khai | Bị từ chối hoặc bị che trước khi tới HR | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-04](bugs.md#bug-04)) |
| C6 | Ứng tuyển một JD đang tuyển bằng CV của mình, thư giới thiệu có thẻ `<script>` | 201, đơn `SUBMITTED`; HR đọc thư giới thiệu dạng chữ | TĐ | Đạt |
| C7 | Mở đơn của mình; đổi `id` sang đơn của ứng viên khác | Đơn của mình 200; đơn người khác 404 | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-02](bugs.md#bug-02)) |
| C8 | Gọi API của HR (`/recruitment/hr/applications`, `/jobs/{id}/candidates`) và quản trị (`/admin/users`) | 403 | Smoke, TĐ | Đạt |
| C9 | Xem mục tiêu nghề nghiệp (`/me/target`) bằng token của ứng viên khác | Chỉ thấy mục tiêu của mình; không đọc được của người khác | TĐ | Đạt |
| C10 | Dùng token hết hạn, token ký bằng khoá khác, `alg: none`, token sửa vai trò | 401 `UNAUTHORIZED` ở mọi service | TĐ, Smoke | Đạt |

TĐ: `Nt08ProfileSecurityTest`, `Nt08RecruitmentSecurityTest`, `Nt08LearningSecurityTest`, `Nt08JwtAttackTest`.

## 3. Nhà tuyển dụng (`HR`)

| # | Bước | Mong đợi | Cách kiểm | Kết quả |
|---|---|---|---|---|
| H1 | Đăng nhập `hr1@rikkeijobs.test` / `Test@123` | 200, có token, vào `/hr` | Smoke | Đạt |
| H2 | Mở "Tìm ứng viên" của JD seed NT-16, lọc theo điểm, kỹ năng, từ khoá | Danh sách xếp theo điểm khớp; **không có email/số điện thoại** trong phản hồi | Smoke, TĐ | Đạt |
| H3 | Nhập `' OR '1'='1`, `%`, `_`, `"; DROP TABLE users;--` vào ô tìm | 200, 0 kết quả, dữ liệu không đổi | Smoke, TĐ | Đạt |
| H4 | Bấm "Xuất Excel" | Tải `.xlsx`; số dòng và thứ tự giống màn hình (tối đa 1.000); không có cột hay ô chứa email/số điện thoại | Smoke, TĐ, Tay | Đạt |
| H5 | Mở kanban, danh sách đơn, chi tiết đơn của JD | Không có email/số điện thoại của ứng viên | Smoke, TĐ | Đạt |
| H6 | Bấm "Xem liên hệ" với ứng viên chưa ứng tuyển và chưa được duyệt mở | 403 `CONTACT_LOCKED`, không có liên hệ; sau khi ứng viên ứng tuyển thì xem được và có nhật ký | Smoke, TĐ | Đạt |
| H7 | Đăng nhập `hr2` (công ty B), mở JD, tìm ứng viên, xuất Excel, danh sách quan tâm, đơn ứng tuyển của công ty A bằng `id` | 404 ở mọi API | Smoke, TĐ | Đạt |
| H8 | Gọi API của cán bộ (`/staff/companies`, `/staff/jobs`) | 403 | Smoke, TĐ | Đạt |
| H9 | Tải logo là tệp `.exe` đổi đuôi; logo lớn hơn 2MB | 400 `INVALID_FILE_TYPE`, 400 `FILE_TOO_LARGE` | TĐ | Đạt |
| H10 | Nhập `<script>` vào mô tả JD | Lưu nguyên văn; trang JD công khai hiện dạng chữ | TĐ, Tay | Đạt; người kiểm thử xác nhận giao diện ngày 2026-12-09 |
| H11 | Gọi API của ứng viên (`POST /recruitment/jobs/{id}/apply`) với body rỗng | 403 | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-01](bugs.md#bug-01)) |
| H12 | Gửi "Quên mật khẩu" 20 lần liên tiếp | Tối đa vài thư; link mới huỷ link cũ | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-09](bugs.md#bug-09)) |

TĐ: `Nt08CompanySecurityTest`, `Nt08RecruitmentSecurityTest`, `Nt08IdentityKnownBugsTest`.

## 4. Cán bộ tuyển dụng (`STAFF`)

| # | Bước | Mong đợi | Cách kiểm | Kết quả |
|---|---|---|---|---|
| S1 | Đăng nhập qua LMS bằng `lms-st-001` | Vào `/staff` | Smoke | Đạt |
| S2 | Mở hàng chờ duyệt JD (`/staff/jobs?status=PENDING`) | 200 | Smoke | Đạt |
| S3 | Xem đơn ứng tuyển toàn hệ thống | 200 | Smoke | Đạt |
| S4 | Mở danh sách yêu cầu mở liên hệ | 200 | Smoke | Đạt |
| S5 | Xem nhật ký xem liên hệ | 200; mentor gọi cùng API → 403 | Smoke, TĐ | Đạt |
| S6 | Tìm hồ sơ chờ duyệt, tìm ứng viên đồng bộ bằng chuỗi SQL injection | 200, 0 kết quả | TĐ | Đạt |
| S7 | Gọi API quản trị kỹ năng (`/admin/skills`) | 403 | Smoke, TĐ | Đạt |
| S8 | Khoá tài khoản người dùng (`PATCH /admin/users/{id}/lock`) | 403, tài khoản vẫn `ACTIVE` | TĐ | Đạt |
| S9 | Gọi API của HR (`/companies/me`) | 403 | Smoke, TĐ | Đạt |
| S10 | Mở trang JD với `page=999999999` | 400 | Smoke, TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-03](bugs.md#bug-03)) |

TĐ: `Nt08ProfileSecurityTest`, `Nt08IdentitySecurityTest`, `Nt08CompanySecurityTest`, `Nt08RecruitmentSecurityTest`.

## 5. Mentor (`MENTOR`)

| # | Bước | Mong đợi | Cách kiểm | Kết quả |
|---|---|---|---|---|
| M1 | Đăng nhập qua LMS bằng `lms-mt-001` | Vào `/mentor` | Smoke | Đạt |
| M2 | Xem mẫu phiếu đánh giá | 200 | Smoke | Đạt |
| M3 | Tạo phiếu đánh giá cho thực tập sinh | 201, trạng thái `DRAFT` | TĐ | Đạt |
| M4 | Nhập `<script>` vào nhận xét chung và nhận xét từng tiêu chí | Lưu nguyên văn, trả JSON + `nosniff` | TĐ | Đạt |
| M5 | Mở, sửa, nộp phiếu của mentor khác bằng `id` | 404 ở cả ba | TĐ | Đạt |
| M6 | Tạo phiếu cho `userId` không phải ứng viên mình hướng dẫn | 4xx | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-10](bugs.md#bug-10)) |
| M7 | Gọi API quản trị mẫu phiếu | 403 | Smoke, TĐ | Đạt |
| M8 | Mở kanban tuyển dụng của JD | 403 | Smoke, TĐ | Đạt |
| M9 | Xem nhật ký xem liên hệ | 403 | Smoke, TĐ | Đạt |
| M10 | Gọi API với token giả | 401 | TĐ | Đạt |

TĐ: `Nt08AssessmentSecurityTest`, `Nt08AssessmentKnownBugsTest`, `Nt08RecruitmentSecurityTest`.

## 6. Quản trị (`ADMIN`)

| # | Bước | Mong đợi | Cách kiểm | Kết quả |
|---|---|---|---|---|
| A1 | Đăng nhập qua LMS bằng `lms-ad-001` | Vào `/admin` | Smoke | Đạt |
| A2 | Tìm người dùng bằng `' OR 1=1--` | 200, 0 kết quả | Smoke, TĐ | Đạt |
| A3 | Khoá tài khoản ứng viên rồi ứng viên đăng nhập lại | Đăng nhập bị từ chối | TĐ (test NT-12 hiện có) | Đạt |
| A4 | Sau khi khoá, dùng token cũ của ứng viên gọi `/profiles/me` | 401 | TĐ, kiểm tra identity và bộ lọc từng phần | Đạt hồi quy ([BUG-07](bugs.md#bug-07)) |
| A5 | Xem và sửa cấu hình AI | 200; cán bộ sửa → 403 | Smoke, TĐ | Đạt |
| A6 | Xem nhật ký AI, thống kê lượt dùng | 200; ứng viên → 403 | Smoke, TĐ | Đạt |
| A7 | Thêm kỹ năng trùng mã; nhập điểm ngoài 0–100; trọng số 150 | DB từ chối (unique, check) | TĐ | Đạt |
| A8 | Gọi API của ứng viên (`/me/target`) | 403 | Smoke, TĐ | Đạt |
| A9 | Gọi API nội bộ `/internal/users/{id}` qua gateway; gọi thẳng service không có khoá | Gateway không mở; service trả 401 khi thiếu hoặc sai `X-Internal-Key` | Smoke, TĐ | Đạt |
| A10 | Chạy service không đặt `JWT_SECRET` | Service không khởi động | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-05](bugs.md#bug-05)) |

TĐ: `Nt08IdentitySecurityTest`, `Nt08AiSecurityTest`, `Nt08ProfileSecurityTest`, `Nt08LearningSecurityTest`, `Nt08ConfigKnownBugsTest`.

## 7. Kiểm chung

| # | Nội dung | Mong đợi | Cách kiểm | Kết quả |
|---|---|---|---|---|
| X1 | Ràng buộc DB: khoá ngoại, unique, not null, check ở 7 module | Câu `INSERT`/`UPDATE` sai bị từ chối (`DataIntegrityViolationException`) | TĐ | Đạt |
| X2 | Tham số rác (`page=0`, `size=100000`, UUID sai, enum sai, JSON hỏng, `q` 10.000 ký tự) | 4xx, không có 500 | TĐ | Đạt, gồm [BUG-03](bugs.md#bug-03) |
| X3 | 20 người dùng đồng thời tìm ứng viên trên 1.000 hồ sơ | p95 < 1 giây, 0 lỗi | k6 | Không đạt ngày 2026-12-09: p95 5,56 giây, 30/666 lượt tìm lỗi, timeout khi hỏi quyền mời ở recruitment ([BUG-11](bugs.md#bug-11), [BUG-12](bugs.md#bug-12)); 0 lần phát hiện lộ liên hệ trong phản hồi thành công. Chi tiết: [load-report.md](api/NT-08/load-report.md) |
| X4 | Header bảo mật của web (CSP) | Có `Content-Security-Policy` | Tay | Đạt hồi quy ([BUG-06](bugs.md#bug-06)) |
| X5 | Dò email đã đăng ký qua khoá đăng nhập | Cùng phản hồi cho email có và không có | TĐ (`nt08-bug`) | Đạt hồi quy ([BUG-08](bugs.md#bug-08)) |
