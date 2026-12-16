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
| candidate3 | Vòng 1 · Kỹ thuật | mentor1 | Mẫu phỏng vấn duy nhất |
| candidate3 | Đợt `IOC-JB-2026-12` | mentor2 | mentor1 không được thấy |
| candidate2 | Vòng 1 · Kỹ thuật | mentor2 | mentor1 không được thấy |

mentor2 chỉ là email trong dữ liệu, không có tài khoản đăng nhập.

## Cách hoạt động

- `GET /mentor/evaluation-tasks` dựng danh sách từ phân công thật: `internships.mentor_email` (Profile) và `interview_rounds.interviewer_email` (Recruitment), khớp với email tài khoản đang đăng nhập. Trạng thái `TODO`, `DRAFT`, `SUBMITTED` lấy từ `evaluations`; `remaining` là số phiếu chưa gửi.
- Hạn của phiếu thực tập là hết ngày thứ 7 sau `end_date`. Hạn của phiếu phỏng vấn là hết ngày thứ 3 sau ngày hẹn của vòng. Cả hai tính theo giờ Việt Nam.
- `POST /mentor/evaluation-tasks` mở phiếu đã có hoặc tạo phiếu nháp. Người không thuộc mentor trả `404`. Đợt chưa có mẫu mặc định trả `400` nếu thiếu `templateId`.
- Khi đợt chưa có mẫu mặc định, mentor có thể dùng mẫu thực tập đang hoạt động để mở và gửi phiếu trên DG-04. Mẫu được lưu trên phiếu. Khi đợt có mẫu mặc định, phiếu nháp phải dùng mẫu đó. Mở mới và gửi phiếu đều kiểm tra lại phân công trong lms-pm. Mở phiếu bằng link TT-04 cần mẫu đã cấu hình cho đợt.
- Phiếu nháp cho phép `score: null` để giữ nhận xét viết trước khi chấm. Gửi phiếu vẫn cần đủ điểm mọi tiêu chí.
- Form tự lưu mỗi 30 giây và khi rời ô. Các lượt lưu chạy lần lượt và không ghi đè chữ đang gõ.
- Cảnh báo rời trang có ở tải lại, đóng tab, liên kết trong ứng dụng và nút Back. Riêng nút Back cần trình duyệt có Navigation API.
- Tên kỹ năng trên phiếu lấy từ danh mục công khai `GET /skills`. Không tải được thì phiếu hiện mã kỹ năng.
- Phiếu quá hạn khi đã qua ngày hạn theo giờ Việt Nam mà chưa gửi. Nhãn này chỉ nhắc, không chặn gửi.
- Danh sách mặc định chỉ hiện phiếu cần làm, hạn sớm nhất lên đầu. Phiếu đã gửi ở `?view=sent`, hạn mới nhất lên đầu, mỗi lần hiện 20 phiếu. Thanh tiến độ chỉ có khi lọc một đợt.

## Nghiệm thu

| Tiêu chí | Cách kiểm |
|---|---|
| mentor1 chỉ thấy người của mình | Danh sách Thực tập có 2 người, Phỏng vấn có 1 người; không có dòng của mentor2 |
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
