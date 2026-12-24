# Popup ứng tuyển và thư viện CV tải lên

Ngày: 26/11/2026. Thiết kế được người dùng duyệt trong chat.

## Mục tiêu

Ứng viên chọn CV hệ thống hoặc tải PDF từ máy, lưu theo tài khoản và chọn lại khi ứng tuyển các vị trí sau. CV đã nộp giữ nguyên dù CV nguồn bị xoá. Giữ API ứng tuyển và cơ chế chống gửi lặp/đối soát hiện có.

## Các hướng đã cân nhắc

- A ban đầu: nâng cấp popup chỉ với CV hệ thống; ít thay đổi nhưng chưa hỗ trợ file cá nhân.
- B đầy đủ: ba nguồn CV, upload và thông tin liên hệ. Nhiều thay đổi hợp đồng dữ liệu hơn nhu cầu hiện tại.
- Hướng được chọn: mở rộng A với ba tab CV hệ thống / CV đã tải / Tải CV mới, lưu file để dùng lại; không thêm form thông tin liên hệ.

## Giao diện được duyệt

- Popup desktop tối đa 680px, radius 16px, padding 24px. Mobile một cột, padding 16px, không tràn ngang ở 360px. Body cuộn, footer tiếp cận được trên màn thấp.
- Header gradient #8F1D2B → #B4232D, tiêu đề Nộp hồ sơ ứng tuyển, tên vị trí và doanh nghiệp; dùng tokens và component theo DESIGN.md.
- CV hệ thống: thẻ radio có tên và vị trí mục tiêu; thẻ chọn viền đỏ/nền hồng nhạt; chưa có CV có link Tạo CV.
- CV đã tải: thẻ radio có tên tệp, dung lượng, ngày tải, thao tác xem. Có thể xoá khỏi thư viện; không ảnh hưởng bản CV của đơn đã nộp.
- Tải CV mới: kéo thả hoặc Chọn tệp, PDF tối đa 5MB (5 * 1024 * 1024 bytes). Hiện tên/dung lượng, Đổi tệp, Xoá lựa chọn và Tải lên và lưu.
- Lưu thành công chuyển sang CV đã tải, thêm và chọn file vừa lưu. Lưu độc lập với gửi đơn: đóng popup chưa nộp vẫn có file trong thư viện.
- Thư giới thiệu không bắt buộc, tối đa 5.000 ký tự, có bộ đếm; giữ nội dung khi thao tác thất bại.
- Ghi chú bản PDF tại thời điểm nộp; footer Huỷ / Gửi ứng tuyển; khoá gửi khi chưa có lựa chọn hợp lệ hoặc đang thực hiện thao tác liên quan.

## Dữ liệu và hành vi

Thư viện riêng theo tài khoản, không dùng localStorage làm nguồn lưu CV. Backend kiểm tra định dạng, dung lượng và quyền sở hữu. Thông tin thiếu không thay bằng dữ liệu giả. Xem CV dùng request có xác thực, không đưa bearer vào URL. Không công khai file qua public profile.

Mỗi tab có tải/rỗng/lỗi/thử lại. Lỗi tải một nguồn không chặn sử dụng nguồn còn lại. Chuyển tab giữ thư giới thiệu nhưng chỉ gửi CV thuộc nguồn đang chọn. Tải mới chưa lưu không thể nộp. Tải/lưu/xoá không được gửi lặp. Không tự lặp upload khi kết quả mạng chưa rõ: tải lại thư viện để kiểm tra trước.

Đổi tài khoản hoặc job không để lộ dữ liệu cũ hay gửi nhầm; hủy/bỏ qua response thuộc phiên trước. Giữ focus trap, Esc và trả focus của Base UI; bàn phím dùng được tabs, radio, chọn file và hành động.

## Ranh giới

Không nhận DOC/DOCX, không chuyển đổi tài liệu, không trích xuất nội dung bằng AI, không thêm hồ sơ liên hệ vào payload. Giữ giới hạn 5 CV hệ thống hiện có; không tự áp giới hạn đó lên thư viện file.

## Nghiệm thu

CV tải lên vẫn có sau reload và dùng được cho đơn khác; tài khoản khác không xem/xoá/nộp bằng file đó; file sai loại/rỗng/quá 5MB bị từ chối ở server; HR đọc đúng bản PDF đã nộp sau khi xoá nguồn. Luồng CV hệ thống, chống gửi lặp và đối soát lỗi mạng tiếp tục hoạt động. Chụp và xem ảnh desktop 1440×1000, tablet 834×1112, mobile 390×844, kiểm tra 360px và bàn phím.
