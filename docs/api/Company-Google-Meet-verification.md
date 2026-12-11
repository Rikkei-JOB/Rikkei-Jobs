# Google Meet theo công ty — kết quả triển khai 10/12/2026

## Phạm vi

Admin cấu hình OAuth tại /admin/google-oauth. HR kết nối một tài khoản tuyển dụng riêng cho công ty tại /hr/company/google. Staff không quản lý các kết nối này. Backend dùng đúng credential của công ty khi ứng viên chốt lịch, giữ email/ICS/reminders và tính chống tạo trùng.

Nhánh codex/company-google-meet kế thừa Google provider tại 587b13c. Chưa merge/push hoặc triển khai production, chưa cấp quyền tài khoản Google thật.

## Kiểm chứng cuối

| Kiểm tra | Kết quả |
| --- | --- |
| Maven recruitment-service và dependencies | 401 tests recruitment +14 common-core, 0 failure/error/skip, BUILD SUCCESS |
| Playwright company-google-meet + UT-06 + slot manager | 27 passed, gồm 11 tests tính năng mới |
| Python OAuth legacy | 10 passed |
| TypeScript | PASS sau next typegen cập nhật route callback đã chuyển layout |
| ESLint | 0 errors; 1 warning có sẵn ở web/commitlint.config.mjs (anonymous default export) |
| Next production build | PASS; callback là dynamic route |
| Compose config --quiet | PASS |
| OpenAPI YAML | Parsed bằng js-yaml hiện có, 4 paths |
| git diff --check | PASS |

Các lệnh tái lập nằm trong [hướng dẫn sử dụng](Company-Google-Meet.md). Chỉ dùng PostgreSQL test riêng: suite có cleanup.

Google token/userinfo/Meet được thay bằng HTTP server cục bộ. Có luồng xuyên backend thật: cấu hình Admin → hai HR cấp quyền → userinfo → hai ứng viên đặt lịch → Bearer khác nhau → confirmation outbox. Đây không phải kiểm chứng Google live. Playwright dùng API fixtures để kiểm tra UI, không được coi là bằng chứng backend.

Giao diện HR đã được xem ảnh tại 360/1440px và kiểm tra thêm 768px; không tràn ngang. Không thay design tokens chung.

## Rà soát độc lập và sửa lỗi

Reviewer đọc phạm vi 587b13c..e40df24, không sửa mã. Năm Important đã tái hiện bằng tests trước khi sửa:

1. **Đổi phiên HR khi đang mở xác nhận:** bản cũ gửi DELETE cho công ty B dù hộp thoại còn hiển thị A. Đã gắn màn/hộp thoại theo actor/company, bind token của phiên ban đầu và kiểm tra trước dispatch.
2. **Callback sai vai trò:** layout cũ ngăn callback mount nên code/state nằm trên URL. Đã chuyển callback ra ngoài layout role gate, scrub/consume state trước, chờ hydrate rồi mới xác minh HR và gửi complete.
3. **Admin PUT thiếu trường:** primitive enabled mặc định false có thể tắt nền tảng. Đã buộc expectedRevision/enabled/clientId có mặt; null enabled bị từ chối, clientId null chỉ hợp lệ khi gửi rõ và tắt tích hợp.
4. **Ghi thành công nhưng trả lỗi:** identity lookup sau commit có thể503. Complete hiện trả metadata từ transaction đã lưu, giữ kiểm tra HR ngay trước ghi.
5. **Authorize trả về sau khi rời trang:** đã chặn ghi sessionStorage/điều hướng khi màn đã unmount hoặc phiên đã đổi.

Backend regressions: malformedFullUpdatesCannotDisableOrClearPlatformConfiguration; committedConnectionReturnsSuccessWithoutAnotherIdentityLookup. Ba Playwright regressions kiểm tra đổi phiên, callback sai role và rời trang khi authorize. Tất cả RED → GREEN; full suite cuối PASS. Không thực hiện vòng reviewer độc lập thứ hai theo workflow native đã chọn.

Ngoài ra, trước review đã sửa bằng regression: partial Meet consent; UTC timestamps; giữ phiên bản trong hộp xác nhận; first-connect race được SQL table lock tái hiện200/200 rồi sửa thành200/409 bằng conditional upsert.

## Quyết định đã thực hiện

- Dùng JDK HttpServer/MockMvc/PostgreSQL và OpenAPI/http requests đã lưu thay vì dựng thêm Postman hosting. Giới hạn: không suy rộng kết quả stub thành Google thật.
- Bỏ đường global refresh token trong provider mới; legacy scheduling tests chuyển sang fixture theo công ty. Không tự gán tài khoản chung cũ sang tenant mới.
- Thêm canDisconnect để HR xóa credential local được kể cả khi Admin tắt tích hợp. Không revoke Google grant hoặc link cũ.
- Timestamps API trả UTC ISO8601 thay vì phụ thuộc múi giờ host.
- Callback là trang ngoài role-gated layout để luôn xóa code; backend complete vẫn bắt buộc JWT HR đúng actor/công ty.
- Khóa mã hóa vận hành bên ngoài DB; giữ pool provisioning riêng tối đa2 kết nối mỗi instance. Cần dự trù kết nối và backup/keyring theo runbook.
- Không thử consent/Workspace admission/chủ phòng vắng mặt/hai buổi Google thật/email Internet vì cần tài khoản và môi trường được cấp quyền.
- Reverse-proxy redaction query callback là bước triển khai ngoài checkout; Next dev đã bỏ log callback, headers no-store/no-referrer có trong mã.

## Điểm nhỏ để lại

Chỉ báo ready kiểm tra có active key và ciphertext; chưa thử giải mã ciphertext cũ khi tạo chỉ báo. Nếu keyring bị cấu hình sai/mất key cũ, giao diện Admin có thể báo đủ cấu hình trong khi thao tác credential thật trả503. Việc sử dụng credential luôn giải mã và fail closed, không tạo phòng bằng tài khoản khác. Cần kiểm chứng khóa/keyring trước production.

## Tích hợp

Tham khảo [thiết lập Admin/HR](Company-Google-Meet.md) và [OpenAPI](company-google-meet-openapi.yaml). Để chạy Meet thật: cấu hình master key và MEET_PROVIDER=google, Admin lưu OAuth client, HR từng công ty đăng nhập/cấp quyền. Không cần role quản trị viên công ty.
