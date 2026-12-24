# Giới hạn tần suất tại API Gateway

Gateway dùng chung một hạn mức cho mỗi IP trên tất cả các route, kể cả API công khai, yêu cầu chưa xác thực, Swagger và đường dẫn không tồn tại. Bộ lọc chạy trước khi xử lý phiên và chọn service. Mỗi yêu cầu đi qua bộ lọc được tính một lần, kể cả khi service trả lỗi. Riêng yêu cầu bị giới hạn tại đây không làm tăng thời gian chờ.

Mặc định mỗi IP được gửi 300 yêu cầu trong 60 giây gần nhất. Khi hết hạn mức, Gateway dừng yêu cầu trước khi chuyển tới service, trả HTTP 429 với mã `RATE_LIMITED` và header `Retry-After` tính bằng giây. Header `X-RateLimit-Limit` và `X-RateLimit-Remaining` cho biết hạn mức và số lượt còn lại. Các yêu cầu preflight CORS và GET/HEAD tới `/actuator/health` cùng đường dẫn con được miễn để hệ thống kiểm tra sức khỏe vẫn hoạt động.

## Cấu hình

| Biến | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `GATEWAY_RATE_LIMIT_PER_MINUTE` | 300 | Số yêu cầu trong cửa sổ trượt 60 giây cho mỗi IP |
| `GATEWAY_RATE_LIMIT_MAX_CLIENTS` | 10000 | Số IP theo dõi đồng thời |
| `GATEWAY_TRUSTED_PROXY` | Trống khi chạy trực tiếp | Tên DNS hoặc IP của một reverse proxy đứng ngay trước Gateway |

Giữ trống tên proxy nếu khách kết nối trực tiếp. Với profile `prod` trên EC2, giá trị mặc định khi chưa đặt biến là `nginx`. Compose dùng `compose.prod.yaml` đặt giá trị mặc định là `caddy`. Đổi biến môi trường khi proxy có tên khác. Chỉ cho phép proxy này truy cập cổng Gateway trên máy chủ. Proxy cần ghi đè hoặc nối IP thực của kết nối vào cuối `X-Forwarded-For`. Gateway chỉ lấy địa chỉ cuối khi bên kết nối đúng là proxy đã cấu hình. Nếu DNS hoặc header không hợp lệ, Gateway dùng IP của kết nối trực tiếp.

## Vận hành

- Mỗi tiến trình Gateway có bộ đếm riêng trong RAM. Khởi động lại làm mới hạn mức. Nếu chạy nhiều replica, cần dùng kho trạng thái chung để giới hạn thống nhất trên cả cụm.
- Người dùng sau cùng một NAT chia sẻ hạn mức. Chọn hạn mức theo lưu lượng thực tế. Khi đủ số IP đang theo dõi, IP mới nhận 429 cho tới khi có chỗ trống. Gateway dọn IP không hoạt động trong 60 giây khi có yêu cầu mới. Tích của hai giới hạn phải từ 1 đến 6 triệu để giới hạn bộ nhớ.
- Các quy tắc riêng ở Nginx và service vẫn hoạt động. Các URL như `/lms-demo/` được proxy trực tiếp tới LMS tiếp tục dùng quy tắc của Nginx.
- Chạy `mvn -pl api-gateway -am test` tại thư mục `server` để kiểm tra. Test tích hợp dùng cổng HTTP tạm và hạn mức hai yêu cầu, không cần gọi production.
