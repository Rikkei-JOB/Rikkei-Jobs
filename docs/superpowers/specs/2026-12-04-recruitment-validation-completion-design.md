# Hoàn thiện validation phỏng vấn và offer

Người dùng yêu cầu triển khai toàn bộ phần còn thiếu của bảng đã đối chiếu. Tiếp tục trên feature/UT-02-jd-applications-pass-fail, giữ các thay đổi chưa commit của phiên làm việc.

## Quyết định triển khai

- Cả HR/mentor phải nhập reason mới (1–1000 ký tự) khi sửa kết quả/ghi chú của vòng đã được đánh giá hoặc đặt lại PENDING. Reason lưu cùng revision, actor và thời gian; không ghi đè ghi chú chuyên môn. NO_SHOW = Không tham dự, phải có nhận xét và lịch hợp lệ đã kết thúc; không suy ra tham dự từ thời gian. NO_SHOW chặn gửi offer cho đến khi xử lý lại vòng.
- Gửi offer kiểm tra lại toàn bộ lịch xác nhận đã kết thúc và không huỷ, kể cả kết quả cũ. Bắt buộc dữ liệu vị trí/nơi làm, lương nguyên dương, ngày bắt đầu >= ngày hiện tại ở Asia/Ho_Chi_Minh. Hạn phản hồi > hiện tại và < 00:00 ngày bắt đầu ở múi giờ Việt Nam. Confirm-onboard chỉ từ ngày bắt đầu; xác nhận lại giữ bản ghi cũ.
- Thu hồi chỉ SENT chưa hết hạn, hồ sơ OFFER, bắt buộc lý do; không thu hồi ACCEPTED/DECLINED/EXPIRED. API nhận offerId để thao tác cũ không thu hồi nhầm bản mới. Chuyển về INTERVIEW và ghi lịch sử/thông báo trong cùng transaction. Gửi lại tạo version và UUID mới, giữ nội dung mọi bản cũ. Mỗi đơn chỉ một bản chưa thu hồi; phản hồi offer cũ bị chặn. API chi tiết HR trả offer hiện hành và offerHistory. Ứng viên đọc lại offer đã thu hồi và lý do nhưng không phản hồi được.
- Các thao tác dùng cùng khóa application; send/revoke/respond/expiry cạnh tranh phải tuần tự. Thông báo/email trỏ đúng version đã tạo sự kiện, không lấy nhầm offer mới nhất. Không sửa nội dung offer đã gửi.

## Approaches

Chọn lưu nhiều version trong offers thay vì ghi đè offer hoặc lưu lịch sử ngoài luồng đọc hiện tại. Bổ sung migration để giữ dữ liệu cũ; latest version làm offer hiện hành. Lý do chỉnh sửa tách khỏi ghi chú để audit có nghĩa. UI tái sử dụng control/form/theme hiện có; backend quyết định điều kiện cuối cùng.

## API contract

- PUT rounds HR/mentor thêm reason tùy chọn trong payload; bắt buộc khi chỉnh bản đã đánh giá. Kết quả thêm NO_SHOW. reason/nhận xét thiếu trả 400; điều kiện lịch hoặc trạng thái sai trả 409.
- POST applications/{id}/offer giữ payload, tăng validation ngày/lịch, trả thêm version và thông tin thu hồi. POST applications/{id}/offer/revoke nhận {offerId, reason}, trả bản REVOKED. 404 nếu không thuộc công ty; 409 nếu offerId không còn là bản hiện hành hoặc không thể thu hồi.
- Chi tiết HR thêm offerHistory; offer là version lớn nhất. Bản thu hồi bất biến nội dung và phản hồi ứng viên bị chặn. Chưa có API sửa trực tiếp.
