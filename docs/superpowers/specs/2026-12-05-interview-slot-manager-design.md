# Quản lý khung giờ phỏng vấn

Người dùng đã duyệt bản phác thảo interview-slot-manager.html trong chat. Triển khai trên feature/UT-02-jd-applications-pass-fail, giữ các thay đổi trước đó.

## Giao diện đã duyệt

Nhóm khung theo ngày; chọn ngày, giờ bắt đầu, thời lượng 30/45/60/90 phút và tự tính giờ kết thúc theo UTC+7. Có thêm khung cùng ngày, nhân bản sang ngày khác, sửa tại dòng, xoá, hoàn tác và Huỷ thay đổi. Tối đa 5 khung, tối thiểu 30 phút, ở tương lai và không chồng lấn. Lưu cả bản nháp một lần với tóm tắt số thêm/sửa/xoá. Xoá hết cần xác nhận riêng. Các thao tác trước khi Lưu không gọi API.

Lịch đã xác nhận hiển thị riêng. Đổi lịch cần lý do, xác nhận rằng lịch cũ chỉ bị huỷ khi lưu đề xuất mới thành công. Lịch đang diễn ra/đã kết thúc chỉ đọc. Lịch sử giữ thời gian, người sửa/huỷ và lý do; không sửa thời gian bản cũ.

## Approaches

Chọn danh sách theo ngày theo phác thảo; không dựng lịch tuần kéo thả. Lưu batch để tránh gửi thông báo nhiều lần. Giữ ID khung không đổi; sửa tạo slot mới và huỷ slot cũ, lưu replacedBy để liên kết lịch sử. Không xoá vật lý. Dùng token slotMutationId ở round cho stale-write và đối chiếu timeout; candidate pick và cập nhật dùng cùng khóa application/round.

## Contract

PUT /recruitment/rounds/{roundId}/slots nhận {mutationId, expectedMutationId, expectedScheduleId, slots:[{id?,startAt,endAt}], reason?, confirmEmpty?}. mutationId là UUID mới cho mỗi lần lưu; expectedMutationId lấy từ round.slotMutationId. Token sai trả 409, không ghi gì. Gửi lại mutationId đã thành công không ghi hoặc thông báo lần nữa. Mã slot chỉ được tham chiếu nếu OPEN cùng round và chưa bắt đầu. Toàn bộ dữ liệu được validate trước khi huỷ/sửa. Khung sửa tạo mã mới, mã cũ bị CANCELLED; khung giữ nguyên giữ cả ID/proposalId. Chỉ can thiệp OPEN tương lai; khung quá khứ giữ lịch sử.

Nếu có lịch SCHEDULED, expectedScheduleId phải khớp, reason bắt buộc, thời gian bắt đầu chưa đến, slots mới không tham chiếu ID cũ và không được rỗng. Huỷ lịch và thông báo nằm cùng transaction với đề xuất mới. API reschedule dạng cũ không được dùng để bỏ qua lý do hoặc sửa lịch đã bắt đầu. API tạo đề xuất cũ được giữ, cũng cập nhật token. Chi tiết HR trả token và metadata lịch sử mở rộng.

## Kiểm chứng

API: giữ ID, thay ID khi sửa, không nhận ID lịch sử/khác round, xoá cuối có xác nhận, stale/concurrent pick và save, retry không nhân đôi, đổi lịch có lý do và rollback khi lỗi. UI: add/edit/duplicate/delete/undo/reset, tính giờ theo Việt Nam kể cả trình duyệt múi giờ khác, xử lý 409/timeout không gửi lại mù, responsive và lịch sử. Không thêm thư viện.
