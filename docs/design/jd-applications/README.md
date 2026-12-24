# Hồ sơ theo JD và đánh giá phỏng vấn

Thiết kế được duyệt ngày 03/12/2026. Ảnh sử dụng dữ liệu HTTP mô phỏng trong Playwright, không phải hồ sơ thật.

- `jobs-{desktop,tablet,mobile}.png`: danh sách JD gồm tin đang tuyển, đã đóng và tin không có hồ sơ.
- `candidates-{desktop,tablet,mobile}.png`: danh sách đơn chỉ thuộc JD đang xem.
- `empty-{desktop,tablet,mobile}.png`: JD hợp lệ chưa có hồ sơ.
- `result-{desktop,tablet,mobile}.png`: form kết quả từng vòng, không có trường điểm.

Kích thước kiểm tra: desktop 1440×1000, tablet 768×1024, mobile 360×780. Các test kiểm tra không tràn ngang; bộ lọc, phân trang và đường quay lại được kiểm tra bằng URL.

Chạy từ thư mục web:

```powershell
npx playwright test e2e/hr-recruitment-by-jd.spec.ts e2e/interview-round-summary.spec.ts
```

Backend giữ nguyên điểm lịch sử nhưng không nhận cập nhật điểm mới; tổng đơn theo JD bao gồm cả WITHDRAWN và các lần nộp lại. Điểm phù hợp JD thuộc nghiệp vụ khác và vẫn giữ nguyên.


Kiểm chứng ngày 04/12/2026: 720 backend test đạt; E2E toàn dự án 283 đạt, 20 bỏ qua theo cấu hình; kiểm tra lại mentor sau chỉnh nhãn 2 đạt. Production build và TypeScript đạt; ESLint không lỗi, còn 1 cảnh báo có sẵn ở commitlint.config.mjs. Reviewer độc lập đã rà soát và lỗi cache JD được sửa, có test tái hiện.


Hai trang danh sách có ô tìm kiếm: tên JD ở danh sách JD, tên ứng viên ở danh sách theo JD. Nhấn Enter hoặc Tìm kiếm để áp dụng, xoá từ khóa rồi tìm lại để bỏ lọc. Từ khóa kết hợp trạng thái, được lưu trên URL và giữ khi vào/ra hồ sơ. Tìm kiếm hỗ trợ không dấu, không phân biệt hoa thường và xét toàn bộ tập kết quả trước phân trang.
