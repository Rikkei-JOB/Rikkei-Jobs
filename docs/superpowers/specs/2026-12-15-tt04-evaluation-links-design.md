# TT-04 · Link đánh giá thực tập từ lms-pm

## Mục tiêu

Cuối đợt, mentor bấm link từ lms-pm để vào đúng phiếu thực tập sinh của mình mà không phải đăng nhập lại. Phiếu nháp mở ở chế độ nhập và phiếu đã gửi mở ở chế độ chỉ xem. TT-04 phụ trách DB, API tích hợp và trang nhận link. Màn nhập và xem phiếu dùng DG-04, nghiệp vụ đánh giá dùng DG-01.

## Hướng triển khai

- Cấp phiên giới hạn vào một `evaluationId` để quyền từ link khớp với phạm vi một phiếu. Phiên `MENTOR` dùng chung sẽ tái sử dụng được auth store hiện tại nhưng có thể mở các chức năng khác của tài khoản mentor.
- Cho mở lại cùng link khi còn hạn, kể cả trên trình duyệt mới. Link dùng một lần sẽ yêu cầu giữ phiên hoặc cấp link mới để xem lại. Ghi `used_at` ở lần đổi link thành công đầu tiên, không gia hạn link theo số lần mở.
- Dùng `GET /evaluate/:token` để tải trang FE và `POST /api/v1/evaluate/redeem` để đổi token, tạo phiên và tìm hoặc tạo phiếu. Cách này giữ thao tác một lần bấm và tránh để request GET đọc trước tạo dữ liệu.

## Cấp link và xác thực phân công

1. `POST /api/v1/integrations/pm/evaluation-links` nhận `{mentorEmail, lmsUserId, batchId}` và trả `{url}`. Thiếu hoặc sai `X-Service-Key` trả `401`. Base URL của FE lấy từ cấu hình.
2. Xác thực bộ ba bằng bản ghi trả về từ `GET /pm/students/{lmsUserId}/internships`. So email sau khi chuẩn hóa. Identity ánh xạ `lmsUserId` sang UUID tài khoản ứng viên. Thiếu thông tin hợp lệ thì từ chối cấp link, lỗi kết nối hệ thống ngoài trả lỗi có thể thử lại.
3. Assessment dùng `internship_batch_links` của TT-03 để đổi mã đợt PM sang UUID của DG-01. Đợt chưa được ánh xạ trả lỗi cấu hình rõ ràng. Dữ liệu demo phải tạo ánh xạ trước khi chạy mock.
4. Token ngẫu nhiên tối thiểu 32 byte, URL-safe, hết hạn sau 7 ngày. `evaluation_links` lưu `id`, `token_hash` duy nhất, `mentor_email`, `user_id`, `batch_id` UUID, `evaluation_id` nullable, `expires_at` và `used_at`. Lần cấp mới hết hiệu lực link cũ cho cùng mentor, ứng viên và đợt. Hai lần cấp đồng thời phải được xử lý tuần tự cho bộ ba này.

## Mở link và làm việc với phiếu

1. Trang công khai `/evaluate/:token` tự gọi `POST /api/v1/evaluate/redeem` với `{token}`. Token sai, hết hạn hoặc bị thay thế đưa về trang lỗi có hướng dẫn liên hệ cán bộ. Trang nhận link và API cấp/đổi link dùng `Cache-Control: no-store`. Trang dùng `Referrer-Policy: no-referrer`, đường dẫn có token được loại khỏi log và được thay bằng URL đích sau khi đổi thành công.
2. Identity tra mentor theo email. Nếu chưa có thì tạo tài khoản `MENTOR`. Nếu email thuộc role khác hoặc tài khoản bị khóa thì từ chối. Nếu trình duyệt đang dùng tài khoản khác, giữ nguyên phiên hiện tại và hiển thị hướng dẫn chuyển tài khoản hoặc mở cửa sổ riêng tư.
3. Assessment tìm hoặc tạo phiếu `INTERNSHIP` theo `(userId, batchId, mentorId)`, gắn `evaluation_id` vào link và lưu `used_at` khi đổi thành công lần đầu. Việc tìm hoặc tạo phải trả cùng một phiếu khi mở nhiều tab hoặc thử lại. Phiếu có sẵn giữ nguyên mẫu. Phiếu mới dùng mẫu `INTERNSHIP` đang hoạt động do nhóm cấu hình cho đợt. Thiếu mẫu trả lỗi cấu hình rõ ràng.
4. Phiên đánh giá có thời hạn tối đa 60 phút, không vượt hạn link, và giới hạn quyền đọc, lưu nháp và gửi trong phạm vi phiếu đó. Backend kiểm tra quyền và trạng thái ở mỗi thao tác. Phiên gắn với link cũ hết hiệu lực khi link bị thay thế. FE có thể đổi lại link còn hiệu lực để tiếp tục phiên hết hạn.
5. Phản hồi đổi link cung cấp `evaluationId` và `status` cho FE. DG-04 nhận ID để mở chi tiết phiếu và lấy trạng thái mới nhất từ backend. `DRAFT` cho phép nhập, `SUBMITTED` chỉ xem. Chốt đường dẫn DG-04 thực tế trước khi nối redirect.

## Nghiệm thu

- Dùng script `npm run evaluation-links -- <batchId>` trong `mock/`. Chuẩn bị cùng một thực tập sinh ở hai đợt, mẫu phiếu theo đợt, tài khoản ứng viên có LMS ID và mentor đúng phân công.
- Kiểm thiếu và sai service key trả `401`, phân công sai bị từ chối, token sửa một ký tự hoặc quá hạn hiện trang lỗi, DB chỉ có token hash.
- Kiểm hai link của cùng ứng viên ở hai đợt mở hai phiếu tương ứng. Mở nhiều tab cùng link chỉ có một phiếu. Phiên của link không thể đọc hay sửa phiếu khác. Cấp lại link làm link cũ hết hiệu lực.
- Gửi phiếu rồi mở lại cùng link bằng trình duyệt chưa đăng nhập. Phiếu ở chế độ chỉ xem và API từ chối cập nhật.
- PR base `test`, tiêu đề bắt đầu `[TT-04]`, kèm OpenAPI, hướng dẫn chạy, dữ liệu mẫu và ảnh các luồng chính.

Các mặc định cần đối chiếu khi tích hợp gồm cấu hình mẫu theo đợt, phiên tối đa 60 phút và đường dẫn đích của DG-04. Đặc tả dùng các hướng đã chọn trong buổi brainstorming, thời hạn phiên và cách hết hiệu lực của link cũ là quyết định bổ sung để luồng có hành vi cụ thể.
