# DG-04 · Mentor xem danh sách cần đánh giá và nhập phiếu

[OpenAPI](dg04-openapi.yaml) · [Request mẫu](DG-04.http) · Phiếu và điểm dùng lại DG-01, link từ lms-pm xem [TT-04](TT-04-evaluation-links.md)

## Chạy thử

1. Bật backend và web theo [README](../../README.md). Bản này sửa Assessment, Profile, Recruitment và Gateway nên cần build lại bốn service đó. Flyway của Assessment tự chạy `V8__mentor_evaluation_tasks.sql`.
2. Nạp dữ liệu mẫu. Chạy lại nhiều lần không tạo trùng.

   ```powershell
   docker cp scripts/dg04/seed.sql rikkei-postgres:/tmp/dg04.sql
   docker exec rikkei-postgres psql -v ON_ERROR_STOP=1 -U postgres -d rikkei_jobs -f /tmp/dg04.sql
   ```

3. Đăng nhập qua LMS SSO bằng tài khoản mẫu `mentor1@rikkeijobs.test` rồi mở **Phiếu đánh giá** (`/mentor/evaluations`). Để thử mở và gửi phiếu thực tập với dữ liệu mẫu, lms-pm phải có phân công tương ứng với ứng viên, đợt và mentor trong bảng bên dưới.

Muốn phần tóm tắt có kỹ năng đã xác thực, đặt `PROFILE_DEMO_DATA_ENABLED=true` cho Profile.

## Dữ liệu mẫu

| Người được đánh giá | Đợt hoặc vòng | Mentor | Mẫu phiếu |
|---|---|---|---|
| candidate1 | Đợt `IOC-JB-2026-09` | mentor1 | Có sẵn (Java Backend) |
| candidate2 | Đợt `IOC-JB-2026-12` | mentor1 | Chưa có, mentor chọn khi bắt đầu |
| candidate3 | Đợt `IOC-JB-2026-12` | mentor2 | mentor1 không được thấy |

mentor2 chỉ là email trong dữ liệu, không có tài khoản đăng nhập.

## Cách hoạt động

- `GET /mentor/evaluation-tasks?context=INTERNSHIP` dựng danh sách từ phân công trong Profile. `remaining` là số phiếu còn phải làm (TODO, DRAFT). Truy vấn `INTERVIEW` trả 403.
- Hạn gửi phiếu là hết ngày thứ 7 sau `end_date` theo giờ Việt Nam.
- `POST /mentor/evaluation-tasks` mở phiếu đã có hoặc tạo phiếu nháp. Người không thuộc mentor trả `404`. Đợt chưa có mẫu mặc định trả `400` nếu thiếu `templateId`.
- Khi đợt chưa có mẫu mặc định, mentor có thể dùng mẫu thực tập đang hoạt động để mở và gửi phiếu trên DG-04. Mẫu được lưu trên phiếu. Khi đợt có mẫu mặc định, phiếu nháp phải dùng mẫu đó. Mở mới và gửi phiếu đều kiểm tra lại phân công trong lms-pm. Mở phiếu bằng link TT-04 cần mẫu đã cấu hình cho đợt.
- Phiếu nháp cho phép `score: null` để giữ nhận xét viết trước khi chấm. Gửi phiếu vẫn cần đủ điểm mọi tiêu chí.
- Form tự lưu mỗi 30 giây và khi rời ô. Các lượt lưu chạy lần lượt và không ghi đè chữ đang gõ.
- Cảnh báo rời trang có ở tải lại, đóng tab, liên kết trong ứng dụng và nút Back. Riêng nút Back cần trình duyệt có Navigation API.
- Tên kỹ năng trên phiếu lấy từ danh mục công khai `GET /skills`. Không tải được thì phiếu hiện mã kỹ năng.
- Phiếu quá hạn khi đã qua ngày hạn theo giờ Việt Nam mà chưa gửi. Nhãn này chỉ nhắc, không chặn gửi.
- Danh sách mặc định chỉ hiện phiếu cần làm, hạn sớm nhất lên đầu. Phiếu đã gửi ở `?view=sent`, hạn mới nhất lên đầu, mỗi lần hiện 20 phiếu. Phiếu đã hủy ở `?view=cancelled`, mới hủy lên đầu. Thanh tiến độ chỉ có khi lọc một đợt và không tính phiếu đã hủy.

## Hủy bản nháp và hủy đánh giá

| Trạng thái | Thao tác |
|---|---|
| Chưa làm (TODO) | Bắt đầu, Hủy đánh giá |
| Nháp (DRAFT) | Tiếp tục, Hủy bản nháp, Hủy đánh giá |
| Đã gửi (SUBMITTED) | Xem phiếu |
| Đã hủy (CANCELLED) | Xem chi tiết |

- **Hủy bản nháp** (`DELETE /evaluations/{id}`) xóa phiếu nháp và điểm. Việc trở về TODO, giữ phân công và hạn, mentor chọn lại mẫu nếu đợt chưa có mẫu mặc định.
- **Hủy đánh giá** (`POST /mentor/evaluation-tasks/cancel`) bắt buộc lý do, tối đa 500 ký tự. Đây là trạng thái cuối, chưa có khôi phục.
- Hai thao tác nằm trong menu `⋯` ở danh sách và ở đầu trang phiếu. Trong trang phiếu, hủy đánh giá lưu nốt nội dung vừa nhập trước; chưa lưu được thì không hủy. Phiếu mở bằng link lms-pm không có menu này.
- Thông tin hủy lưu ở `evaluation_task_cancellations` (V9), khóa theo mentor, thực tập sinh và đợt. Việc TODO chưa có phiếu nên `evaluation_id` để trống. Phiếu nháp thì giữ nguyên nội dung và chuyển `evaluations.status` thành `CANCELLED`.
- Việc đã hủy không mở, tạo, lưu hay gửi lại được: API trả `409 EVALUATION_CANCELLED`, kể cả khi mở bằng link lms-pm (TT-04).
- Tạo phiếu, hủy bản nháp và hủy đánh giá khóa dòng đợt trước rồi mới khóa dòng phiếu. Lưu và gửi khóa dòng phiếu. Gửi và hủy cùng lúc thì chỉ một yêu cầu thành công.
- Hủy không ghi bằng chứng kỹ năng nên không đổi hồ sơ năng lực.

Dữ liệu để thử: chạy [seed-cancel-cases.sql](../../scripts/dg04/seed-cancel-cases.sql), rồi đăng ký phân công với mock theo ghi chú cuối file.

Các phiếu phỏng vấn cũ được lưu lịch sử. Mentor truy cập trực tiếp bằng ID nhận 404. Đường dẫn `/mentor/schedule` và `/mentor/reviews` đưa Mentor về `/mentor/evaluations`.

## Nghiệm thu

| Tiêu chí | Cách kiểm |
|---|---|
| mentor1 chỉ thấy người của mình | Danh sách có 2 phân công thực tập của mentor1 |
| Nhập dở, tải lại vẫn còn nháp | Nhập một điểm và một nhận xét chưa có điểm, rời ô, chờ "Đã lưu lúc hh:mm", tải lại |
| Gửi xong không sửa được | Nhập đủ điểm, Gửi đánh giá, xác nhận; phiếu thành **Đã gửi · Chỉ xem**, `PUT` trả `409` |
| Rời trang khi chưa lưu có cảnh báo | Tắt Assessment, sửa một ô rồi bấm liên kết, Back hoặc tải lại |
| Số phiếu còn lại đúng | Sau khi gửi một phiếu, "Còn 2 phiếu chưa gửi" thành "Còn 1 phiếu chưa gửi", phiếu chuyển sang mục Đã gửi |

```powershell
mvn -f server/pom.xml -pl services/assessment-service,services/profile-service,services/recruitment-service -am test
npm --prefix web run test:e2e -- e2e/dg04-mentor-evaluations.spec.ts e2e/tt04-evaluation-links.spec.ts
```

## Ảnh màn hình

Ảnh chụp từ dữ liệu giả của `dg04-mentor-evaluations.spec.ts`.

- Danh sách: [desktop](screenshots/DG-04/01-danh-sach-desktop.png), [tablet](screenshots/DG-04/01-danh-sach-tablet.png), [mobile](screenshots/DG-04/01-danh-sach-mobile.png)
- Nhập phiếu: [desktop](screenshots/DG-04/02-nhap-phieu-desktop.png), [tablet](screenshots/DG-04/02-nhap-phieu-tablet.png), [mobile](screenshots/DG-04/02-nhap-phieu-mobile.png)
- [Chọn mẫu phiếu](screenshots/DG-04/03-chon-mau-phieu.png), [xác nhận gửi](screenshots/DG-04/04-xac-nhan-gui.png), [đã gửi, chỉ xem](screenshots/DG-04/05-da-gui-chi-xem.png)
