# Chấm kết quả sau giờ kết thúc phỏng vấn

Người dùng đã chọn mốc sau giờ kết thúc. Áp dụng cho cả HR và mentor: PASS/FAIL chỉ được lưu khi lịch xác nhận hiện hành ở trạng thái SCHEDULED hoặc DONE và giờ máy chủ >= endAt. Không suy ra giờ kết thúc từ scheduledAt cũ. Lịch bị huỷ, chưa chọn lịch hoặc lịch tương lai bị chặn. DONE cũng phải kiểm tra endAt. PENDING và ghi chú vẫn được lưu khi đơn ở INTERVIEW, theo phân quyền hiện có; không tự hoàn thành lịch khi chỉ lưu ghi chú.

## Approaches

Chọn kiểm tra sau endAt thay vì sau startAt theo xác nhận người dùng. Tái sử dụng InterviewQueryService.scheduleMap để backend và dữ liệu HR/mentor dùng cùng lịch. Không bổ sung trạng thái, migration hoặc API mới. Danh sách mentor bổ sung schedule vào trường sẵn có của InterviewRoundResponse. UI giải thích lý do, khóa chọn kết quả khi chưa đủ điều kiện và tự mở lại khi đến endAt; backend quyết định cuối cùng.

## Contract

Hai PUT cập nhật vòng của HR và mentor giữ nguyên payload. PASS/FAIL bị từ chối với HTTP 409 nếu chưa có lịch xác nhận hợp lệ hoặc chưa đến endAt; không ghi revision, không đổi kết quả, không hoàn thành lịch. Tại đúng endAt được phép. Ghi chú PENDING không bị điều kiện thời gian chặn. Không thay đổi luật offer trong lần này.
