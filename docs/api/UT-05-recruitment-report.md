# UT-05 · Báo cáo tuyển dụng

HR xem dữ liệu của doanh nghiệp theo phiên đăng nhập. STAFF có thể lọc theo doanh nghiệp, JD và tên khóa ứng viên. Hai vai trò mở **Báo cáo tuyển dụng** từ menu.

## Chạy và nạp dữ liệu

1. Khởi động môi trường dev từ thư mục gốc bằng `docker compose up -d --build`. Chạy frontend theo hướng dẫn trong [README](../../README.md). Đảm bảo các migration Flyway đã chạy và tài khoản dev đã được tạo.
2. Nạp script vào PostgreSQL dev. Theo cấu hình mặc định, từ PowerShell chạy:

   ```powershell
   Get-Content scripts/ut05/seed-recruitment-report.sql -Raw | docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U postgres -d rikkei_jobs
   ```

3. Đăng nhập HR mẫu `hr1@rikkeijobs.test` với mật khẩu dev `Test@123`, hoặc chọn `staff1` trong tab Qua LMS.

Seed dùng ID cố định và có thể chạy lại. Trên môi trường dev có dữ liệu khác, chọn đúng JD fixture để so sánh số. Tên doanh nghiệp có thể là tên dev đã tồn tại.

| Bộ lọc | Kết quả kỳ vọng |
| --- | --- |
| JD **UT-05 Java Developer**, 04–06/12/2026 | 10 lượt xem, 5 đơn, 3 phỏng vấn, 1 offer, 0 nhận việc. Tỷ lệ lần lượt 50 đơn/100 lượt xem, 60%, 33,33% và 0%. |
| JD trên, khóa **UT-05 Java**, 04–06/12/2026, vai trò STAFF | 3 lượt xem, 3 đơn, 2 phỏng vấn, 1 offer, 0 nhận việc. Lượt xem ẩn danh nằm ngoài bộ lọc. |
| JD **UT-05 Data Analyst**, 14–15/12/2026, vai trò STAFF | 2 đơn, 5 phỏng vấn. Tỷ lệ Ứng tuyển → Phỏng vấn là 50% (1/2). |
| JD **UT-05 Data Analyst**, vai trò HR của công ty A | Tất cả số đếm bằng 0, kể cả khi gửi `companyId` của công ty B. |
| 01–02/01/2026 với JD fixture | Tất cả số đếm bằng 0 và biểu đồ có hai ngày. |

## Kiểm tra

```powershell
pwsh -NoProfile -File scripts/ut05/verify-recruitment-report.ps1
cd web
npm run test:e2e -- e2e/ut05-recruitment-report.spec.ts
```

Script xác minh JSON và đọc nội dung XLSX qua gateway. Kiểm thử Playwright bao gồm bộ lọc của từng vai trò, kỳ trống, lỗi tải và xuất theo bộ lọc đang hiển thị. Đặt `UT05_LIVE_API` và `NEXT_PUBLIC_API_URL` cùng trỏ tới gateway đã nạp fixture để chạy thêm lượt chụp màn hình bằng API thực. Gateway cần cho phép origin của Playwright, mặc định `http://127.0.0.1:3101`.

- [OpenAPI UT-05](ut05-openapi.yaml)
- [Ảnh HR trên desktop](../design/ut05-recruitment-report/hr-desktop.png)
- [Ảnh HR trên điện thoại](../design/ut05-recruitment-report/hr-mobile.png)

Biểu đồ phễu đếm phát sinh. Tỷ lệ chuyển đổi hồ sơ lấy cùng một nhóm ở mỗi cặp bước và chốt đến hết ngày kết thúc. Khoảng ngày tối đa 3.660 ngày để giới hạn kích thước chuỗi theo ngày trên API và trong Excel.
