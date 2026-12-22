# Chọn HR phỏng vấn và chi nhánh trên offer

## Mục tiêu

HR chọn người phỏng vấn và chi nhánh làm việc từ dữ liệu của công ty. Backend xác minh lựa chọn khi lưu vòng hoặc gửi offer.

## Các phương án đã cân nhắc

- **Người phỏng vấn:** Chỉ cho chọn HR cùng công ty, hoặc mở thêm danh sách Mentor. Chốt chỉ chọn HR và thu hồi quyền truy cập vòng phỏng vấn của Mentor.
- **Địa điểm offer:** Cho chọn mọi chi nhánh đang hoạt động của công ty, hoặc giới hạn theo tỉnh của JD. Chốt giới hạn theo tỉnh của JD để địa điểm trong offer phù hợp với tin tuyển dụng.

## Thêm vòng phỏng vấn

- Ô **Người phỏng vấn** cho chọn một HR đang hoạt động trong cùng công ty. Danh sách ghim **Tôi** ở đầu và cho tìm theo tên hoặc email để phân biệt người trùng tên. HR xác nhận lựa chọn trước khi lưu.
- Form gửi ID của HR. Backend kiểm tra HR thuộc công ty của đơn ứng tuyển, có quyền hoạt động và có email dùng được. Email lấy từ tài khoản đã được xác minh để phục vụ lịch và thông báo. API tạo vòng yêu cầu ID hợp lệ.
- Áp dụng chặn quyền Mentor ở máy chủ cho cả vòng mới và vòng cũ. Rà soát API xem và cập nhật vòng, dữ liệu vòng xuất hiện ở lịch hoặc trang Mentor, cùng các API danh sách, mở và truy cập trực tiếp phiếu đánh giá gắn với vòng phỏng vấn. Điều chỉnh giao diện Mentor tương ứng. Giữ dữ liệu lịch sử để HR quản lý và duy trì luồng đánh giá thực tập của Mentor.

## Gửi mới và gửi lại offer

- Ô **Chi nhánh làm việc** hiển thị tên và địa chỉ. HR chọn một chi nhánh đang hoạt động của công ty trong các tỉnh của JD gắn với đơn ứng tuyển.
- Chọn sẵn chi nhánh gắn trực tiếp với JD nếu chi nhánh thỏa điều kiện trên. Khi JD chưa gắn chi nhánh hoặc chi nhánh đó đã mất điều kiện, để trống cho HR chọn. Khi danh sách rỗng, báo lý do và chặn gửi. Khi tải lỗi, cho phép thử lại.
- Form gửi `branchId`. Backend đọc lại dữ liệu JD và chi nhánh khi gửi để từ chối lựa chọn ngoài phạm vi hoặc đã ngừng hoạt động. Nếu lựa chọn vừa mất hiệu lực, form tải lại danh sách để HR chọn lại.
- Lưu tên và địa chỉ chi nhánh tại thời điểm gửi vào `workLocation`. Offer đã gửi và lịch sử tiếp tục hiển thị địa điểm đã lưu khi thông tin chi nhánh hoặc JD thay đổi. Chọn chi nhánh trên offer áp dụng cho offer đó.

## Kiểm chứng

- HR tự chọn mình hoặc chọn HR hợp lệ khác cùng công ty. API từ chối tài khoản khác công ty, bị khóa hoặc lựa chọn không còn hợp lệ lúc lưu. Kiểm tra email lịch lấy từ tài khoản HR được chọn.
- Mentor gọi trực tiếp API cũng không xem hay cập nhật được vòng phỏng vấn, kể cả vòng cũ từng được giao. Kiểm tra cả đường truy cập thông qua phiếu đánh giá. Luồng đánh giá thực tập vẫn hoạt động.
- Offer chọn sẵn đúng chi nhánh đã gắn khi hợp lệ. HR có thể chọn chi nhánh hợp lệ khác và thấy đúng địa chỉ trên offer. Kiểm tra JD chưa gắn chi nhánh, JD có nhiều tỉnh, danh sách rỗng và lỗi tải.
- API từ chối chi nhánh khác công ty, ngoài tỉnh của JD hoặc đã ngừng hoạt động sau khi mở form. Thay đổi địa chỉ sau khi gửi không ảnh hưởng bản offer đã lưu.
