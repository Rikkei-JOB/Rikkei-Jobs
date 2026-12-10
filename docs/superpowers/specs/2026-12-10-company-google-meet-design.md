# Google Meet riêng theo công ty — Admin cấu hình OAuth, HR kết nối

Ngày 10/12/2026. Vai trò và mô hình đã được người dùng chốt trong chat; các chi tiết kỹ thuật dưới đây là đề xuất triển khai để duyệt cùng plan.

## Yêu cầu đã chốt
- Admin nền tảng quản lý cấu hình Google OAuth chung.
- HR quản lý một kết nối Google tuyển dụng cho công ty mình; các HR cùng công ty sử dụng chung.
- Staff không được quản lý OAuth chung hoặc kết nối Google của doanh nghiệp.
- Không thêm role quản trị viên công ty.
- Hiển thị email/trạng thái; thay đổi và ngắt kết nối có xác nhận. Không trả token/secret về giao diện.
- Mô hình này thay thế tài khoản Google chung toàn hệ thống.

## Approaches và lựa chọn
Đã cân nhắc một tài khoản cho toàn nền tảng và một tài khoản theo công ty; người dùng chọn theo công ty. Không yêu cầu từng HR cấp quyền riêng. OAuth client chung thuộc nền tảng; mỗi công ty cấp quyền cho tài khoản Google riêng.

## Đề xuất triển khai
Giữ toàn bộ tích hợp trong recruitment-service, nơi đang đặt lịch và tạo phòng; không đưa token sang company-service. Admin có trang cấu hình OAuth, HR có trang kết nối dưới hồ sơ công ty. OAuth authorization code với PKCE/state dùng đăng nhập JWT hiện có; kết nối mới chỉ thay thế kết nối cũ sau khi cấp quyền thành công và kiểm tra version.

Secret và refresh token mã hóa AES-GCM bằng khóa vận hành bên ngoài DB/Git. Kết nối theo companyId từ principal; API ứng viên tạo phòng xác định companyId từ application đã khóa, không từ client. Giữ lịch, email/ICS, reminders, độc lập transaction provisioning và UNKNOWN từ nhánh triển khai trước.

Không tự liên kết dữ liệu phòng cũ không rõ company/owner với tài khoản mới. Thay tài khoản có thể ảnh hưởng quyền chủ trì các phòng cũ; giữ metadata owner và link lịch sử, không tự đổi link đã gửi.

## Giới hạn
Không tích hợp Calendar, không tự revoke link khi hủy hoặc ngắt kết nối. Không bảo đảm tài khoản công ty A không vào được phòng B khi được chia sẻ link; quyền vào phòng là chính sách Meet. Không thực hiện consent, gọi Google hoặc gửi email thật trong kiểm thử tự động.

## Tiêu chí nghiệm thu
Admin-only cấu hình; HR-only kết nối đúng công ty; JWT hết hạn/HR bị khóa/replay/state sai đều không thay kết nối. Không rò token/secret ở API/log/URL/storage trình duyệt. Không tạo Meet bằng tài khoản sai công ty. Thử lại không nhân đôi phòng; không fallback sang tài khoản chung. UI có loading/error/empty/connected/reconnect/conflict và hoạt động desktop/tablet/mobile.
