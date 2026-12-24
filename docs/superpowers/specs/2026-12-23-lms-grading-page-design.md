# Thiết kế: Trang chấm khóa học của giảng viên trong LMS giả lập

Ngày: 2026-12-23. Quy mô: thay đổi nhỏ (thiết kế ngắn).

## Mục đích

Chức năng đăng ký khóa học bổ sung kỹ năng (DT-02, DT-03) lấy khóa học và trạng thái hoàn thành từ LMS. LMS hiện là mock, nên trạng thái "hoàn thành" đang được đánh dấu bằng lệnh SQL hoặc `PATCH /mock/enrollments`. Dự án đã deploy, và cả người chấm lẫn nhóm cần tự thao tác được trên bản deploy mà không cần SQL hay API thủ công. Ở LMS thật, giảng viên là người chấm khóa học, nên trang giả lập đóng vai bảng chấm của giảng viên.

## Mục tiêu

- Một trang web trong mock cho phép xem các lượt ghi danh và đặt `progress`, `score`, `status` (kể cả "Hoàn thành").
- Chạy được trên bản deploy, chỉ truy cập được qua link có khóa bí mật.
- Sau khi chấm, Rikkei Jobs thấy kết quả khi sinh viên bấm **Làm mới** (`POST /me/enrollments/refresh`) hoặc khi cron chạy.

## Không làm (non-goals)

- Không mô phỏng LMS đầy đủ: không ghi danh, không nội dung khóa học, không giao diện sinh viên.
- Không đẩy ngược kết quả về backend. Giữ cơ chế "bấm Làm mới" hiện có.
- Không đổi 11 endpoint trong `docs/mock-contract.md`. Không đổi code backend hay web.

## Điều không được xảy ra (anti-goals)

- Không mở `/mock/*` ra internet, không đưa `X-Service-Key` vào JS của trình duyệt.
- Không để trang chấm mở khi chưa đặt `LMS_GRADING_KEY`.
- Không ghi khóa chấm vào `/mock/requests` hay log.

## Các cách đã cân nhắc

- **A. Thêm bảng chấm vào cổng LMS đã có (đã chọn).** Không phải mở `/mock/*`, dùng lại router `/lms-demo` và kiểm tra Origin của `lms-portal.js`. Nhược điểm: phải tách phần chấm khỏi điều kiện `LMS_PORTAL_ORIGIN`, vì trang chấm có công tắc riêng.
- **B. Mở `/mock/*` kèm khóa và làm trang tĩnh.** Bị loại: khóa lộ ở trình duyệt, API sửa dữ liệu không có kiểm tra người dùng.
- **C. Làm màn hình trong `web/`.** Bị loại: giảng viên thành một phần của Jobs, cần endpoint backend mới và phải sửa hợp đồng mock.

## Thiết kế

Các điểm do tôi quyết, cần bạn kiểm tra, đánh dấu (*).

**Đường dẫn và chặn truy cập (không có đăng nhập, theo yêu cầu của bạn)**
- Trang mặc định dành cho giảng viên LMS, không có tài khoản hay mật khẩu. Mở bằng `GET /lms-demo/grading/<LMS_GRADING_KEY>` (mã trong `mock/lms-grading.js`, tách khỏi `lms-portal.js`; tệp tĩnh `mock/portal/grading.html`, `grading.js`, dùng lại `portal.css`).
- API cùng tiền tố khóa: `GET /lms-demo/grading/<khóa>/enrollments` (danh sách) và `POST /lms-demo/grading/<khóa>/enrollments` (chấm một lượt). Khóa sai hoặc thiếu trả 404.
- Công tắc: chỉ bật khi mock có biến `LMS_GRADING_KEY` (*, tối thiểu 16 ký tự ngẫu nhiên, so sánh bằng `timingSafeEqual`). Không đặt biến thì mọi đường dẫn chấm trả 404, giống cổng portal hiện tại. Không hiện liên kết tới trang này ở bất kỳ đâu trên Jobs.
- Các `POST` vẫn đi qua kiểm tra `Origin` và `application/json` sẵn có. Khóa không được ghi vào `/mock/requests` hay log (*).
- Chấp nhận rủi ro: ai có link đều chấm được. Phù hợp cho dữ liệu demo. Nếu lộ link thì đổi `LMS_GRADING_KEY` và khởi động lại mock.

**Dữ liệu và thao tác**
- Danh sách: mỗi lượt ghi danh kèm tên sinh viên, tên khóa học, `progress`, `score`, `status`.
- Chấm: một form cho mỗi dòng với `progress` (0–100), `score` (null hoặc 0–10), `status`. Nút nhanh **Hoàn thành** đặt `progress=100`, `status=COMPLETED`, và `score` do giảng viên nhập (*).
- Khi trạng thái là `COMPLETED`, điểm là bắt buộc (không null, 0–10), vì learning-service chỉ ghi bằng chứng kỹ năng khi khóa hoàn thành có điểm hợp lệ. Trang từ chối `COMPLETED` thiếu điểm và không cho xóa điểm của khóa đã hoàn thành.
- Việc kiểm tra giá trị dùng chung với `PATCH /mock/enrollments`: tách thành một hàm trong `server.js` để hai nơi cùng gọi, không chép lại luật.
- Trang có ghi chú: "Bên Rikkei Jobs, sinh viên bấm Làm mới để thấy kết quả."
- Danh sách trống thì hiển thị hướng dẫn ghi danh từ Jobs trước.

**Triển khai**
- `server.js` truyền thêm hàm lấy danh sách ghi danh/khóa học và hàm cập nhật cho `mountPortal`.
- Proxy chỉ chuyển đúng `/lms-demo/grading/*` tới mock, bỏ cookie và khóa dịch vụ, không ghi access log. Đã thêm vào `infra/deploy/Caddyfile` (bản NT-09) và `infra/deploy/portal-server.conf` (Nginx). Cổng đăng nhập `/lms-demo/login` không nằm trong phạm vi.
- Cập nhật `mock/README.md` và `docs/lms-google-production.md` (cách bật, biến `LMS_GRADING_KEY`).

**Kiểm thử**
- Mở rộng `mock/test/lms-portal.test.js`: không đặt khóa hoặc sai khóa bị 404, sai Origin bị 403, giá trị sai bị 400, chấm thành công đổi dữ liệu mà `GET /lms/enrollments/{id}` đọc được, và khóa không xuất hiện trong `/mock/requests`.
- Chạy `npm --prefix mock test`.

## Để người thực hiện quyết

- Giao diện chi tiết (bố cục bảng, màu), theo phong cách `portal.css` hiện có.
- Tên và thông báo lỗi tiếng Việt cụ thể.

## Quy trình

Theo `CLAUDE.md`: nhánh `feature/<MÃ-TASK>-<tên>` tạo từ `origin/test`, PR vào `test`. Chưa có mã task cho việc này, nên cần bạn cho mã hoặc dùng quy ước sẵn của nhóm.
