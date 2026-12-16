# TT-04 · Link đánh giá từ lms-pm

[OpenAPI](tt04-openapi.yaml) · [Thiết kế](../superpowers/specs/2026-12-15-tt04-evaluation-links-design.md)

## Chạy thử

1. Bật backend và web theo [README](../../README.md). Thiết lập khóa ngẫu nhiên `EVALUATION_SESSION_SECRET` dài ít nhất 32 byte, dùng cùng giá trị ở Identity và Assessment. `WEB_BASE_URL` là địa chỉ web. Nếu cấu hình `PM_EVALUATION_SERVICE_KEY`, dùng cùng giá trị trong `SERVICE_KEY` khi gọi script. Nếu dùng `LMS_SERVICE_KEY` làm khóa lms-pm, khai báo biến này rõ ràng trong Assessment. Đặt `INTERNAL_SERVICE_KEY` nhất quán cho ba service Identity, Assessment và Profile. Compose có khóa mẫu dành cho demo.
2. Sau khi Flyway của Assessment chạy, tạo fixture và ánh xạ hai đợt. Thay `rikkei-postgres` bằng tên container PostgreSQL local nếu khác.

   ```powershell
   pwsh -File scripts/tt04/seed.ps1 -DatabaseContainer rikkei-postgres
   ```

3. Với mock chạy từ Node, đặt `MOCK_DATA_FILE` theo đường dẫn script in ra trước khi chạy `npm start` trong `mock/`. Assessment phải trỏ `LMS_BASE_URL` về mock đó. Với mock Compose dùng riêng cho demo, nạp fixture và gọi reload:

   ```powershell
   docker cp "$env:TEMP/tt04-mock-data.json" infra-mock-1:/app/data.json
   Invoke-RestMethod -Method Post http://localhost:9000/mock/reload
   ```

4. Tạo link từ danh sách thành viên của mock PM đang chạy. Dùng `MOCK_PM_URL` nếu mock chạy ở cổng khác và `MOCK_PM_SERVICE_KEY` nếu khóa đọc danh sách khác khóa cấp link.

   ```powershell
   Push-Location mock
   npm run evaluation-links -- IOC-JB-2026-09
   npm run evaluation-links -- IOC-JB-2026-12
   Pop-Location
   ```

Ứng viên mẫu `lms-sv-001` có mentor `mentor1@rikkeijobs.test`. Cả hai đợt dùng mẫu Java Backend. Dùng DB demo mới để kiểm cả việc tạo nháp và gửi phiếu.

## Ảnh nghiệm thu

- [Phiếu nháp](screenshots/TT-04/01-phieu-nhap.png)
- [Phiếu đã gửi, chỉ xem](screenshots/TT-04/02-phieu-da-gui.png)
- [Trang link lỗi](screenshots/TT-04/03-link-loi.png)

## Nghiệm thu

- Thiếu hoặc sai `X-Service-Key` khi cấp link trả `401`.
- Hai link của cùng ứng viên mở hai phiếu với hai đợt tương ứng.
- Sửa một ký tự token hoặc đặt `expires_at = CURRENT_TIMESTAMP` cho link cần kiểm trong DB demo. Trang hiển thị hướng dẫn liên hệ cán bộ.
- Gửi phiếu rồi mở lại URL gốc trong cửa sổ riêng tư. Phiếu hiển thị **Đã gửi · Chỉ xem**. Gọi cập nhật phiếu đã gửi trả `409`.
- Cột `assessment.evaluation_links.token_hash` lưu chuỗi hex 64 ký tự. Mở thành công lần đầu cập nhật `evaluation_id` và `used_at`. Cấp lại link vô hiệu hóa link và phiên cũ.

Các mã lỗi tích hợp gồm `INVALID_SERVICE_KEY` (401), `EVALUATION_ASSIGNMENT_MISMATCH` (403), `EVALUATION_LINK_INVALID` (404), `EVALUATION_BATCH_UNMAPPED` và `EVALUATION_ACCOUNT_MISMATCH` (409), `EVALUATION_LINK_EXPIRED` (410), `EVALUATION_INTEGRATION_UNAVAILABLE` (503).

Màn `/evaluate/form/{evaluationId}` nằm ngoài layout bắt đăng nhập chung và dùng API DG-01. Màn này và `/mentor/evaluations/{id}` của [DG-04](DG-04-mentor-evaluations.md) dùng chung `EvaluationForm` (tự lưu nháp, hộp xác nhận trước khi gửi, cảnh báo khi rời trang), chỉ khác nguồn phiên. Phiên từ link chỉ đọc được một phiếu nên màn này không có phần tóm tắt ứng viên.

Mở phiếu qua link TT-04 cần đợt đã ánh xạ và có mẫu thực tập đang hoạt động. Cả TT-04 và DG-04 đều kiểm tra tài khoản ứng viên có LMS ID và phân công mentor từ lms-pm khi tạo và gửi phiếu. Qua DG-04, mentor có thể chọn mẫu cho từng phiếu khi đợt chưa cấu hình. Sai mẫu đã cấu hình trả `EVALUATION_TEMPLATE_MISMATCH` (409). Link mở phiếu khi thiếu mẫu thực tập đang hoạt động trả `EVALUATION_TEMPLATE_UNCONFIGURED` (409).

Để nghiệm thu mục **Phản hồi mentor**, mở một phiếu nháp, chấm đủ tiêu chí, điền ô **Nhận xét chung** rồi gửi. HR và ứng viên xem cùng nhận xét ở chi tiết đợt thực tập. Phiếu đã gửi chỉ xem nên dùng cặp ứng viên và đợt mới khi cần kiểm thử lại.

## Nâng cấp dữ liệu

Migration `V6.1` đối soát phiếu trùng trước khi V7 áp dụng ràng buộc duy nhất. Phiếu chính ưu tiên trạng thái đã gửi. Nếu có nhiều phiếu đã gửi, ưu tiên lần gửi gần nhất, sau đó đến thời điểm cập nhật và ID để kết quả xác định được. Các phiếu lịch sử giữ ID, điểm, nhận xét và trạng thái. Bảng `assessment.legacy_internship_evaluation_duplicates` giữ mã đợt gốc và ID phiếu chính. Các phiếu lịch sử được tách khỏi đợt để link chỉ mở phiếu chính.

Môi trường đã chạy V7 với `FLYWAY_OUT_OF_ORDER=false` cần bật cài đặt này cho lần triển khai V6.1, rồi có thể trả về cấu hình cũ. Checksum V7 giữ nguyên.

## Kiểm thử qua gateway

Dùng stack dev riêng với PostgreSQL mới, mock nạp `mock/data.json`, dữ liệu mẫu Identity và Company đã bật. Nạp `scripts/tt02/seed.sql` để ứng viên mẫu sẵn sàng ghép, rồi chạy `scripts/tt04/seed.ps1 -DatabaseContainer <container>` để ánh xạ mẫu phiếu. Dùng trực tiếp SQL TT-02 để bước ghép do kiểm thử thực hiện.

```powershell
$env:TT04_LIVE = '1'
node scripts/tt04/verify-placement-flow.mjs
```

Kiểm thử ghép ứng viên đang chờ, xác nhận danh sách HR hiển thị chưa đồng bộ, đồng bộ rồi kiểm tra 0 task nghiệm thu. Mentor mở link từ đợt vừa ghép, chấm đủ tiêu chí và gửi phiếu. HR thấy nhận xét đã gửi. Với cổng hoặc khóa khác mặc định, đặt `TT04_API_URL`, `MOCK_PM_URL`, `MOCK_PM_SERVICE_KEY` và `PM_EVALUATION_SERVICE_KEY` theo stack kiểm thử.
