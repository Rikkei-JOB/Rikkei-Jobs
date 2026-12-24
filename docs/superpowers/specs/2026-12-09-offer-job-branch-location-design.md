# Địa điểm offer theo chi nhánh của JD

## Mục tiêu và phạm vi

Khi HR tạo hoặc gửi lại offer, địa điểm làm việc lấy từ chi nhánh đang gắn với JD ứng viên đã ứng tuyển. HR xem thông tin qua trường chỉ đọc, không nhập địa điểm hoặc chọn chi nhánh khác. Mục tiêu là bảo đảm offer thống nhất với JD.

Không thay đổi điều kiện phỏng vấn, lương, ngày bắt đầu, hạn phản hồi hoặc quy trình thu hồi và phản hồi offer. Không sửa địa điểm của offer đã gửi.

## Các phương án đã cân nhắc

- Dropdown chọn mọi chi nhánh: loại vì người dùng yêu cầu offer phải trùng chi nhánh JD.
- Dropdown chỉ có chi nhánh JD và khóa chỉnh sửa: đáp ứng ràng buộc nhưng thể hiện như có lựa chọn.
- Trường chỉ đọc: người dùng đã chọn vì địa điểm được xác định từ JD.

## Quy tắc đã thống nhất

1. Form gửi mới và gửi lại offer hiển thị tên chi nhánh, địa chỉ và thành phố từ chi nhánh của JD trong trường chỉ đọc.
2. JD chưa gắn chi nhánh: chặn gửi offer, giải thích HR cần cập nhật chi nhánh cho JD trước.
3. Chi nhánh ngừng hoạt động: chặn gửi mới và gửi lại offer, yêu cầu cập nhật chi nhánh hợp lệ cho JD.
4. Backend xác định địa điểm từ JD và kiểm tra chi nhánh thuộc đúng công ty, còn hoạt động khi gửi. Không tin địa điểm do trình duyệt cung cấp.
5. Khi gửi thành công, lưu tên và địa chỉ chi nhánh tại thời điểm gửi vào offer. Đổi tên, địa chỉ, trạng thái chi nhánh hoặc đổi chi nhánh JD về sau không làm thay đổi offer đã gửi.
6. Offer cũ và lịch sử các phiên bản tiếp tục hiển thị địa điểm đã lưu. Khi gửi lại sau thu hồi, lấy chi nhánh hiện tại của JD và kiểm tra lại.

## Hướng kỹ thuật đề xuất

Đây là lựa chọn kỹ thuật đề xuất, chưa phải yêu cầu riêng của người dùng:

- Tái sử dụng trường văn bản `workLocation` hiện có để lưu nội dung địa điểm tại thời điểm gửi; không cần sửa dữ liệu offer cũ.
- Bổ sung dữ liệu địa điểm cho form qua luồng đọc thông tin đơn/JD hiện có. Company-service là nguồn dữ liệu JD và chi nhánh; recruitment-service xác minh lại trước khi tạo offer.
- Không gọi được nguồn dữ liệu hoặc dữ liệu chưa tải xong: không cho gửi và hiển thị lý do cùng khả năng thử lại; không quay về nhập tay.
- Cách ghép chuỗi địa điểm và chi tiết hợp đồng API được chốt trong kế hoạch triển khai theo cấu trúc hiện có.

## Kiểm chứng cần có

- Chi nhánh hợp lệ: form chỉ đọc, gửi thành công, địa điểm lưu đúng dữ liệu máy chủ.
- JD thiếu chi nhánh, chi nhánh ngừng hoạt động hoặc khác công ty: backend từ chối gửi.
- Gửi yêu cầu trực tiếp với địa điểm tự sửa không thể tạo offer có địa điểm khác JD.
- Dữ liệu chi nhánh thay đổi sau khi mở form: backend kiểm tra lại lúc gửi.
- Sau khi gửi, cập nhật chi nhánh không đổi địa điểm trong offer và lịch sử; gửi lại dùng dữ liệu hiện tại.
- Offer cũ vẫn đọc được; lỗi tải dữ liệu không cho phép gửi với địa điểm trống hoặc tự nhập.

## Trạng thái

Người dùng đã duyệt thiết kế ngày 2026-12-09. Kế hoạch triển khai: `docs/superpowers/plans/2026-12-09-offer-job-branch-location.md`.
