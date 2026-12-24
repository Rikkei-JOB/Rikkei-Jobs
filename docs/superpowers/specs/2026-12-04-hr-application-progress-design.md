# Thanh tiến trình hồ sơ HR

Đã được người dùng chọn: thanh chỉ hiển thị, bên dưới thông tin ứng viên và trên các tab. Luồng: Đã gửi → Sàng lọc → Phỏng vấn → Offer → Nhận việc. Bước hiện tại đỏ trầm, bước đã qua đỏ nhạt, bước tiếp theo xám; mobile xếp dọc. Không đạt/Đã rút giữ tiến trình đến giai đoạn kết thúc và có thông báo; Nhận việc hiển thị hoàn tất.

## Approaches

Tái sử dụng ApplicationProgress thay vì tạo thanh riêng hoặc cho phép bấm chuyển bước. Người dùng đã chọn phương án chỉ hiển thị. Bổ sung tiêu đề và lớp bề mặt tùy chọn, tách CSS tiến trình để dùng chung với theme hiện có. Dữ liệu lấy từ status/history; việc cập nhật vẫn qua khối Chuyển bước. Không thêm API hoặc thư viện.
