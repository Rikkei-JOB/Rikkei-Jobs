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

4. Đặt `MOCK_DATA_FILE` cho script trên máy local và tạo link:

   ```powershell
   $env:MOCK_DATA_FILE = "$env:TEMP/tt04-mock-data.json"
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
