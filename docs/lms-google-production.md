# Đăng nhập LMS mô phỏng và Google cho HR

## Bản phát hành dùng Nginx

Giữ HTTPS cùng tên miền cho Jobs, API và Campus LMS. Xem [hướng dẫn local](../mock/README.md) nếu chạy trên máy cá nhân. Không dùng cấu hình hoặc mật khẩu thử nghiệm local trên máy chủ.

- Build web với `NEXT_PUBLIC_API_URL=/api/v1`, `NEXT_PUBLIC_LMS_MOCK=portal` và `NEXT_PUBLIC_LMS_LOGIN_URL` để trống.
- Trong mock, đặt `MOCK_WEB_ORIGIN` và `LMS_PORTAL_ORIGIN` bằng origin HTTPS của Jobs, không thêm dấu gạch chéo cuối. Đặt `LMS_PORTAL_HASH` và `LMS_PORTAL_ADMIN_HASH` bằng hai hash bcrypt riêng trong kho cấu hình máy chủ. Thiếu hash thứ hai sẽ tắt Admin. Giữ cổng mock trong mạng Docker nội bộ.
- Đặt `LMS_DEV_TICKETS_ENABLED=false` trong identity-service. Bỏ cấu hình đăng nhập demo cũ của identity-service sau khi đã chuyển các hash sang mock.
- Nginx dùng resolver DNS nội bộ Docker và biến `$api` trỏ tới gateway. Nạp [map cookie và giới hạn tốc độ](../infra/deploy/portal-http.conf) ở cấp http, tránh khai báo lại zone nếu đã có. Trong server HTTPS nạp [các đường dẫn](../infra/deploy/portal-server.conf) thay cho location demo cũ. Tiếp tục chặn `/api/v1/auth/dev/`. Chỉ cookie LMS được chuyển vào mock.
- Sao lưu PostgreSQL trước khi thay image. Flyway V5 thêm cột nullable `users.google_subject` và chỉ mục duy nhất. V6 lưu yêu cầu duyệt, chuyển liên kết Google cũ sang chờ duyệt và thu hồi phiên cũ của những liên kết đó. Bản cũ vẫn hoạt động khi cột để trống. Kiểm tra nginx -t, sức khỏe ba dịch vụ, trạng thái `/lms-demo/session`, `/api/v1/auth/google/config` và luồng tại `/login` sau khi cập nhật.
- Phiên LMS và vé chưa đổi lưu trong bộ nhớ của một instance mock. Khi khởi động lại mock, người dùng cần bắt đầu lại luồng nếu đang đăng nhập.

## Trang chấm khóa học của giảng viên (DT-04)

Trang giả lập phần giảng viên LMS chấm khóa học bổ sung kỹ năng, dùng khi đánh giá trên bản deploy thay cho lệnh SQL. Xem chi tiết ở [mock/README.md](../mock/README.md#trang-chấm-khóa-học-của-giảng-viên-dt-04).

- Đặt `LMS_GRADING_KEY` trong `.env.production` (tạo bằng `openssl rand -hex 16`), rồi tạo lại riêng container `mock`. Để trống thì trang tắt.
- Link gửi cho người chấm: `https://rikkei-jobs.duckdns.org/lms-demo/grading/<LMS_GRADING_KEY>`. Không có đăng nhập, ai có link đều chấm được. Lộ link thì đổi khoá và tạo lại `mock`.
- Caddy (`infra/deploy/Caddyfile`) và Nginx (`infra/deploy/portal-server.conf`) chỉ chuyển đúng `/lms-demo/grading/*` tới mock, bỏ cookie và khoá dịch vụ, không ghi access log. Nginx chạy `nginx -t` trước khi nạp lại. Không mở các đường dẫn `/lms-demo/` khác và `/mock/*`.
- Sau khi chấm, sinh viên bấm **Làm mới** bên Jobs để thấy kết quả.

## Lưu ghi danh và điểm LMS qua lần thay container

Khi chạy local bằng `docker compose up -d --build mock`, Docker tự nạp [compose.override.yaml](../compose.override.yaml). Volume `lms_enrollments` giữ ghi danh và điểm khi tạo lại container. Image khởi tạo mảng rỗng cho volume mới. Trước khi thay container cũ có dữ liệu trong bộ nhớ, cần xuất dữ liệu như hướng dẫn bên dưới. Lệnh `docker compose down -v` sẽ xóa volume. Nếu dùng `-f` thì thêm `-f compose.override.yaml` vào lệnh local để bật lưu dữ liệu.

Đặt `LMS_STATE_FILE` cho dịch vụ `mock` nếu cần giữ ghi danh, tiến độ và điểm. Mount cả thư mục dữ liệu riêng vào container và đặt biến trỏ đến file JSON trong thư mục đó, ví dụ `/campus/enrollments.json`. Tài khoản chạy mock phải có quyền ghi thư mục để thay file dữ liệu sau mỗi lần cập nhật. Dùng một instance mock cho mỗi file.

Trước lần chuyển đầu tiên, dừng thao tác ghi danh và chấm điểm trong lúc xuất dữ liệu từ instance đang chạy. Khởi tạo file bằng mảng bản ghi đã xuất, hoặc bằng `[]` nếu bắt đầu với dữ liệu trống. Mock từ chối khởi động khi file cấu hình bị thiếu hoặc không phải mảng JSON. Phiên và vé SSO tiếp tục lưu trong bộ nhớ.

## Bật Google cho doanh nghiệp

Trong [Google Auth Platform](https://console.cloud.google.com/auth/clients), chọn Web application của dự án nhóm. Đặt Authorized JavaScript origins là `https://rikkei-jobs.duckdns.org`. Đây là luồng popup Google Identity Services dùng ID token. Không dùng thông tin xác thực hay callback Google Meet.

Đặt `GOOGLE_LOGIN_CLIENT_ID` trong môi trường của identity-service, rồi tạo lại riêng container này. Không dùng Client Secret. Không cần build lại web. Khi chưa cấu hình, web hiện nút Google ở trạng thái khóa, vẫn cho đăng nhập email và không nạp JavaScript Google. Kiểm tra bằng tab [Doanh nghiệp](https://rikkei-jobs.duckdns.org/login?tab=hr).

| API | Hành vi |
| --- | --- |
| GET /api/v1/auth/google/config | Trả clientId và nonce, đặt cookie HttpOnly Secure 5 phút. Hai trường rỗng khi tắt. |
| POST /api/v1/auth/google | Gửi credential. Khi được yêu cầu, bổ sung đối tượng profile và mật khẩu Jobs hiện tại nếu liên kết HR cũ. |
| POST /api/v1/auth/register-hr | Gửi email, password, confirmPassword và profile. Trả 202 khi tiếp nhận. Chưa cấp phiên đăng nhập. |
| 403 GOOGLE_PENDING hoặc GOOGLE_REJECTED | Chưa được duyệt hoặc đã bị từ chối. Không cấp phiên. |
| GET /api/v1/auth/hr-requests | Chỉ Admin. Tối đa 100 yêu cầu đang chờ, cũ nhất trước. |
| POST /api/v1/auth/hr-requests/{id} | Chỉ Admin. Gửi approve dạng boolean, kèm companyId khi duyệt. Thành công trả 204. |
| /api/v1/companies/hr-onboarding | Admin tìm hoặc tạo công ty và cấp HR tại đường dẫn con /{id}/hr-accounts trước khi ghi quyết định. |

## Quy trình xét duyệt

1. Người dùng chọn **Đăng ký** cạnh nút **Đăng nhập** hoặc đăng nhập qua Google ở tab Doanh nghiệp. Cả hai cách đều yêu cầu thông tin công ty và người tuyển dụng. Trường website được phép để trống. Xem [EmployerProfile](../server/services/identity-service/src/main/java/com/rikkei/jobs/identity/dto/request/EmployerProfile.java) để biết từng trường.
2. Khi dùng Google, email lấy từ token đã xác minh. HR đã có tài khoản xác nhận mật khẩu Jobs trước khi liên kết. Việc gửi yêu cầu sẽ thu hồi phiên HR cũ. Khi chờ duyệt hoặc bị từ chối, tài khoản chưa được phép truy cập.
3. Admin vào [Duyệt doanh nghiệp](https://rikkei-jobs.duckdns.org/admin/employers), xác minh người đại diện và mã số thuế rồi chọn công ty hoặc tạo mới. Với HR đã có tài khoản, công ty được cố định. Staff không có quyền xét duyệt yêu cầu này.
4. Admin duyệt hoặc từ chối. Với người mới, giao diện cấp HR cho công ty rồi ghi quyết định. Nếu bước thứ hai lỗi, làm mới danh sách và duyệt lại. Chưa có phiên trong giai đoạn trung gian. Mỗi quyết định lưu mã Admin và thời điểm xét duyệt. Flyway V7 bổ sung các trường hồ sơ và hỗ trợ cả đăng ký email. Bản băm mật khẩu trong yêu cầu bị xóa sau quyết định.
5. HR đăng nhập lại sau khi được duyệt, bằng phương thức đã đăng ký. Khi cần đổi mật khẩu bắt buộc, yêu cầu đó vẫn có hiệu lực.

Gateway chỉ chuyển cookie nonce của Google tới POST /api/v1/auth/google. Không ghi token, mật khẩu hoặc cookie vào log. Đồng bộ các phiên bản identity-service, company-service, api-gateway và web. Chặn đăng nhập trong thời gian khôi phục nếu bản cũ thiếu bước duyệt.

Khi cấp quyền LMS tạm thời, dùng `LMS_PORTAL_TEMPORARY` ở mock với bản băm riêng từng tài khoản và thời điểm hết hiệu lực. Đợt cấp ngày 22/12 có thời hạn 24 giờ. Không lưu mật khẩu thật vào repo. HR dùng tab Doanh nghiệp.

Kiểm thử bằng GoogleIdentityTest, AuthFlowIntegrationTest, GoogleNonceFilterTest và Playwright google-login.spec.ts. Các ca mô phỏng không thay thế đăng nhập bằng tài khoản Google thật.
