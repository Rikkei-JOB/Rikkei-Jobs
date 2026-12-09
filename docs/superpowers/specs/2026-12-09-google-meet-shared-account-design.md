# Google Meet bằng tài khoản tuyển dụng chung

Trạng thái: bản thiết kế chờ người dùng duyệt. Ngày: 09/12/2026.

## Mục tiêu và lựa chọn đã xác nhận

Người dùng chọn Google Meet REST API (phương án 3) và một tài khoản Google tuyển dụng chung. Backend thay mặt tài khoản này tạo phòng khi ứng viên chốt khung giờ. Người phỏng vấn và ứng viên nhận link, dùng tài khoản riêng để tham gia.

## Approaches

Đã cân nhắc nhập link thủ công, Google Calendar API và Google Meet REST API. Người dùng chọn Meet REST API; ứng dụng tiếp tục quản lý lịch, email và nhắc lịch. Đã cân nhắc mỗi HR kết nối Google riêng và một kết nối tuyển dụng chung; người dùng chọn kết nối chung.

Đề xuất của người viết: cấu hình OAuth ở phía vận hành cho một tài khoản toàn hệ thống, không xây trang kết nối cho từng HR. Nếu triển khai nhiều doanh nghiệp, tất cả vẫn dùng cùng tài khoản tổ chức; không đổi phân quyền và cách ly dữ liệu lịch hiện có.

## Hiện trạng

Recruitment-service đã có MeetRoomClient và HttpMeetRoomClient gọi mock /meet/rooms. InterviewSchedulingService.pick gọi tạo phòng trong transaction đang khóa vòng/ứng viên/người phỏng vấn; lỗi Meet trả 503 và rollback lịch. Pick lặp lịch đã xác nhận trả lại lịch cũ.

Email xác nhận/hủy có ICS, outbox thử lại và nhắc trước 24 giờ/1 giờ đã tồn tại. Không xây lại các phần này. Luồng đổi lịch hiện hủy lịch cũ và cho ứng viên chọn khung mới; khung mới được tạo phòng mới.

## Cấu hình và OAuth (đề xuất)

Thêm lựa chọn provider mock/google, mặc định mock cho tương thích phát triển. Chế độ google yêu cầu client ID, client secret và refresh token của tài khoản tuyển dụng; thiếu cấu hình phải báo lỗi rõ, không âm thầm dùng mock.

Tài liệu vận hành hướng dẫn bật Meet API, cấu hình OAuth consent và cấp quyền offline cho tài khoản chung bằng công cụ thiết lập cục bộ. Công cụ chỉ phục vụ người vận hành, dùng redirect localhost đã đăng ký, kiểm tra state, không cung cấp endpoint công khai trong ứng dụng. Secret/token chỉ lưu trong cấu hình bí mật ngoài Git, không đưa lên frontend hoặc log. Không yêu cầu gửi mật khẩu/token qua chat.

Backend tự đổi refresh token lấy access token, cache theo expires_in với khoảng đệm, đồng bộ khi làm mới. Refresh token bị thu hồi cần vận hành cấp quyền lại. Dùng scope meetings.space.created; không cần Calendar hoặc Drive. Chi tiết script và tên cấu hình giao cho người triển khai chọn theo quy ước repo.

## Tạo phòng và chống gọi lặp (đề xuất)

Google provider gọi POST https://meet.googleapis.com/v2/spaces và lấy name, meetingUri. Chỉ lưu link HTTPS hợp lệ của Google Meet. Dùng HTTP client hiện có, đặt timeout cho cả token và Meet. Không thêm SDK nếu RestClient đáp ứng được.

Giữ giao diện MeetRoomClient và API đặt lịch đồng bộ: thành công trả lịch SCHEDULED có meetUrl; thất bại không tạo lịch/email xác nhận. Không nhận trạng thái phòng mới trên frontend.

Google spaces.create không có idempotency key trong hợp đồng. Thêm bảng ánh xạ phòng theo slotId có khóa duy nhất, provider và trạng thái CREATING/READY/UNKNOWN/FAILED cùng spaceName/meetUrl khi biết. Ghi nhận lần tạo và kết quả bằng transaction riêng, để READY tồn tại kể cả transaction đặt lịch sau đó rollback. Migration giữ lịch cũ nguyên vẹn; provider mock giữ hành vi hiện có.

Claim CREATING commit trước khi gọi Google, chỉ một caller được quyền gọi. READY tái sử dụng cho đúng slot, không chia sẻ phòng giữa các slot. Caller gặp CREATING không gọi thêm; trả lỗi tạm thời. Nếu timeout sau gửi request, lỗi phản hồi không xác định hoặc crash, đánh dấu UNKNOWN (CREATING quá thời hạn cũng coi là UNKNOWN), không tự tạo lại. READY chỉ công bố sau khi kết quả đã lưu bền vững; lỗi lưu sau Google thành công cũng là trường hợp cần đối soát. Thời hạn CREATING phải lớn hơn tổng timeout của luồng gọi, không dùng hết lease làm lý do tự gọi lại.

Lỗi xác định chưa tạo phòng (ví dụ Google từ chối quyền/quota) ghi FAILED và cho phép lần thao tác sau thử lại; không tự retry POST mù. UNKNOWN cần vận hành đối soát theo runbook: ghi nhận phòng đã xác minh hoặc xác nhận reset để tạo phòng mới, chấp nhận khả năng phòng mồ côi. Không cam kết exactly-once tại ranh giới Google/DB. Runbook không yêu cầu thao tác trên secret trong SQL. Cơ chế đối soát cụ thể và thông điệp lỗi giao cho người triển khai, không mở API quản trị mới.

## Phạm vi và giới hạn

Giữ lịch, chống trùng giờ, phân quyền, outbox, ICS và nhắc lịch. Không thêm ghi hình, Calendar sync, đồng chủ trì, hay tự động vô hiệu hóa URL khi hủy. Không thay đổi yêu cầu cấp quyền của người tham gia để giả định ai có link cũng vào được.

Trước vận hành thật phải thử bằng tài khoản dự kiến: người phỏng vấn/ứng viên vào phòng khi tài khoản tổ chức vắng mặt, cả người ngoài tổ chức. Chính sách tài khoản Google có thể ảnh hưởng quyền vào phòng. Nếu thử nghiệm không đáp ứng, báo lại để chọn cấu hình/vận hành chủ phòng phù hợp trước khi phát hành; không tự mở rộng quyền truy cập phòng.

## Kiểm chứng và bàn giao

Kiểm tra OAuth refresh/cache, token bị thu hồi, response lỗi/URL sai, READY dùng lại sau rollback, concurrent callers, UNKNOWN không tạo lại, crash khi đang tạo, provider mock và cấu hình thiếu. Chạy kiểm thử đặt lịch, đồng thời, email/ICS và lifecycle liên quan; dùng stub Google cục bộ cho kiểm thử tự động, không giả là kiểm chứng Google thật.

Bàn giao hướng dẫn cấu hình OAuth/Compose, runbook UNKNOWN và cấp quyền lại, biến môi trường mẫu không chứa secret, kết quả kiểm thử và ghi rõ nếu chưa thể kiểm chứng với tài khoản Google thật.

## Tài liệu tham chiếu

- https://developers.google.com/workspace/meet/api/reference/rest/v2/spaces/create
- https://developers.google.com/workspace/meet/api/guides/authenticate-authorize
