# Popup ứng tuyển với thư viện CV

Thiết kế được duyệt ngày 26/11/2026. Ba tab CV hệ thống / CV đã tải / Tải CV mới, nhận PDF tối đa 5MB, lưu theo tài khoản để dùng lại.

Ảnh do Playwright tạo với **API fixture**, có nhãn trực tiếp trên ảnh; dữ liệu tên công ty, việc làm và file là dữ liệu kiểm thử, không phải kết quả đọc dữ liệu thật.

| Tiền tố | Viewport |
| --- | --- |
| desktop | 1440×1000 |
| tablet | 834×1112 |
| mobile | 390×844 |
| narrow | 360×640 |

Mỗi kích thước có `system`, `saved` và `upload`. Body cuộn độc lập, footer luôn tiếp cận được. Kiểm thử hình ảnh kiểm tra tràn ngang, vị trí CTA và trả focus sau đóng. Kiểm thử hành vi bao gồm lưu rồi chọn lại sau reload, đổi nguồn, lỗi lưu/đối soát, xoá, preview có xác thực, chống gửi lặp, bàn phím, đổi tài khoản và phản hồi danh sách cũ sau upload.

Backend được kiểm tra riêng bằng Spring MockMvc/PDF thật và PostgreSQL riêng cho recruitment; các ảnh này không thay thế kiểm tra kết nối dịch vụ thật.
