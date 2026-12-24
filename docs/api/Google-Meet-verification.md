# Google Meet — kiểm chứng triển khai ngày 09/12/2026

## Kết quả

- Nhánh: `codex/google-meet-shared-account`, fork từ `test` tại `b2daa65`.
- Java: `mvn -f server/pom.xml -pl services/recruitment-service -am test` — **377 tests recruitment-service + 14 tests common-core**, không failure/error/skip, BUILD SUCCESS.
- Python: `python -m unittest discover -s scripts -p test_google_meet_oauth.py` — **10 tests**, OK trên Windows, gồm tạo file bằng DACL bảo vệ ngay tại CREATE_NEW.
- `docker compose --env-file .env.example config --quiet` và `git diff --check` thành công.
- Không thay frontend; không chạy lại bộ test/build frontend không liên quan.

Google được thay bằng JDK HttpServer cục bộ. Luồng mock hiện có cũng chạy HTTP/SMTP thực với test sink. Kết quả trên xác nhận hành vi ứng dụng đối với các stand-in này, không xác nhận tài khoản Google thật.

## Rà soát và sửa lỗi

Một reviewer độc lập đã đọc nhánh ban đầu. Các lỗi Critical/Important được tái hiện trước khi sửa, sau đó chạy lại test và toàn bộ suite:

| Vấn đề | Regression chứng minh sửa |
| --- | --- |
| Secret OAuth và bearer có thể vào log DEBUG/FINE | credentialsAreAbsentFromDebugAndTransportLogs |
| Redirect hoặc JSON chưa được đọc hết vẫn nhận thành công | rejectsRedirectEvenWithAValidSpaceBody; rejectsTrailingJsonTokensAndMalformedTrailingContent |
| Outer booking làm cạn pool cho transaction lưu phòng | saturatedOuterPoolStillCreatesAndSavesOneRoom |
| Manual recovery cho lưu URL không hợp lệ | invalidManualRecoveryCannotBecomeReady |
| File token Windows có khoảng thời gian dùng ACL kế thừa | test_windows_private_file_cannot_be_opened_by_a_reader_before_first_write |

Các test responseTimeoutIsUncertainAndDoesNotRetry và timeoutAfterHeadersAndDroppedResponseDoNotRetry xác nhận timeout, stall body sau headers và đóng kết nối đột ngột không tự POST lại.

Bản sửa được xác nhận bằng RED → GREEN và suite cuối; không thực hiện lượt reviewer độc lập thứ hai theo workflow đã chọn.

## Quyết định đã thực hiện

1. Dùng JDK HttpServer theo mẫu boundary test sẵn có thay vì dựng thêm Postman server. Giới hạn: không suy rộng thành kết quả Google thật.
2. Dùng Maven đã cài trong wrapper distribution vì mvn chưa có trên PATH. Không thay đổi runtime ứng dụng.
3. Dành pool Hikari riêng tối đa 2 kết nối mỗi instance cho mọi thao tác provisioning, kể cả đọc READY. Chi phí: cộng thêm tối đa 2 kết nối vào ngân sách PostgreSQL; tránh pool chính bị giữ hết bởi booking.
4. Giữ SimpleClientHttpRequestFactory để timeout cả body; tắt riêng JUL logger HttpURLConnection có thể ghi Authorization. Chi phí: mất wire trace của logger này trong cùng JVM; không được bật raw wire logging khi có credential.
5. Chưa thực hiện consent, tạo phòng, kiểm tra khách ngoài tổ chức/chủ vắng mặt, hai buổi thật đồng thời hoặc email Internet vì cần môi trường và tài khoản được cấp quyền. Đây vẫn là điều kiện kiểm chứng trước production.
6. Calendar sync và tự revoke URL khi hủy giữ ngoài phạm vi thiết kế đã duyệt. Hủy lịch trong ứng dụng không làm URL Google hết hiệu lực.

## Điểm nhỏ để lại

- 401 đến muộn từ access token cũ có thể xóa cache token mới và gây thêm một lần refresh. Không làm tạo phòng trùng hoặc thay đổi người tham gia.
- Lỗi từ chối xác định như 403/429 hiện dùng cùng thông báo “phòng đang được tạo” với trường hợp đang xử lý. HTTP vẫn là 503, không xác nhận lịch; thông báo có thể gây khó hiểu khi xử lý sự cố.

## Điều kiện sử dụng

Làm theo [hướng dẫn thiết lập](Google-Meet-setup.md) để cấp quyền tài khoản tuyển dụng chung và cung cấp bốn biến cấu hình. Mặc định vẫn là mock; chưa bật Google hoặc triển khai production trong lần thực hiện này.
