# Kết quả kiểm thử NT-08 ngày 09/12/2026

Kiểm thử trên nhánh `feature/NT-08-kiem-thu-xuyen-suot-bao-mat`, mã gốc `9e37aa5` sau merge `test`, kèm sửa xung đột migration company từ `V11__internship_job_metadata.sql` thành `V13__internship_job_metadata.sql`.

## Môi trường và phạm vi

- Backend được build từ source hiện tại bằng JDK 21.0.11 và Maven 3.9.11. Build toàn bộ backend thành công. JAR mới được nạp vào các container local.
- Docker có khoảng 3,5 GiB RAM. Backend chạy theo hai đợt, mỗi service dùng `JAVA_TOOL_OPTIONS=-Xmx192m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2`. Thiết lập nằm trong file override tạm của phiên kiểm thử.
- Dùng dữ liệu local hiện có với 1.000 ứng viên seed NT-16 và JD seed #1. Không chạy lại script reset seed.
- Frontend chạy Next.js dev. C4 và H10 do người dùng xác nhận đạt ngày 09/12, trên frontend hiện tại và Docker image backend trước khi build lại. Lượt này kiểm lại API bằng bộ tự động, chưa kiểm lại hai màn hình trên backend vừa build.

## Kết quả

| Hạng mục | Kết quả | Bằng chứng |
|---|---|---|
| Bộ chính, tag `nt08` | 122/122 đạt, 0 lỗi, 0 bỏ qua, Maven exit 0 | [Kết quả theo lớp](main-results-2026-12-09.json) |
| Nhóm lỗi, tag `nt08-bug` | 11 test thất bại, 0 lỗi khởi tạo, 0 bỏ qua | [Tên test và assertion](known-bugs-results-2026-12-09.json) |
| Smoke Core | 34 đạt, 1 không đạt ở S10, exit 1 | [Log Core](smoke-core-2026-12-09.txt) |
| Smoke Extended | 7/7 đạt, exit 0 | [Log Extended](smoke-extended-2026-12-09.txt) |
| Xuất Excel thực tế | 1.000 ứng viên, 1.002 hàng gồm tiêu đề JD và header, 0 ô công thức, 0 khớp mẫu liên hệ | [Kết quả quét](manual-results-2026-12-09.json) |
| BUG-06, header web | HTTP 200, thiếu CSP, X-Frame-Options và Referrer-Policy | [Kết quả trực tiếp](manual-results-2026-12-09.json) |
| BUG-07, token sau khóa | Hồ sơ trước khóa 200, khóa 200, token cũ vẫn đọc hồ sơ 200 thay vì 401. Đã mở khóa lại tài khoản mẫu sau kiểm thử | [Kết quả trực tiếp](manual-results-2026-12-09.json) |
| BUG-12, tra quyền mời | 20 người mất 598 ms, 1.000 người mất 7.078 ms, cả hai HTTP 200. Lượt 1.000 người vượt timeout 5 giây của company | [Số liệu](invitability-results-2026-12-09.json) |
| Tải 20 VU, 60 giây | 666 lượt tìm, 30 lỗi, p95 5.561,3 ms, exit 99 | [Summary](load-summary-20vu-2026-12-09.json) |
| Tải 5 VU, 60 giây | 812 lượt tìm, 0 lỗi, p95 1.009,3 ms, exit 99 | [Summary](load-summary-5vu-2026-12-09.json) |

Nhóm `nt08-bug` dùng `maven.test.failure.ignore=true` để chạy đủ các module. Maven exit 0 của lượt này đi kèm 11 assertion thất bại. Các test tái hiện BUG-01, BUG-02, BUG-03, BUG-04, BUG-05, BUG-08, BUG-09, BUG-10 và BUG-11 vẫn đỏ.

Hai đợt smoke có tổng 42 kiểm tra, trong đó 41 đạt và 1 không đạt. Loại hai lần kiểm đăng nhập mentor/admin được lặp ở Extended thì có 39/40 kiểm tra duy nhất đạt. Đã thực hiện đủ hai đợt cho 5 vai trò qua gateway.

Summary k6 đếm thêm một request đăng nhập trong trường `requests`. Số lượt tìm ở bảng được lấy từ tổng pass/fail của check `status 200`. Cả hai lượt tải có 0 vi phạm kiểm tra liên hệ trong các phản hồi thành công. Lượt 20 VU chạy trước lượt 5 VU. Kết quả chịu ảnh hưởng tài nguyên máy và bộ đệm đã được làm nóng. Xem [báo cáo tải](load-report.md).

## Lỗi migration phát hiện khi kiểm thử

Lần chạy đầu dừng tại company-service vì hai file cùng phiên bản Flyway `V11`. Source sau merge có cả migration chi nhánh và metadata thực tập. Database local mới áp dụng đến `V10`.

Đã đổi migration metadata thực tập sang `V13`, build sạch company-service và chạy lại toàn bộ bộ `nt08`. Company-service khởi động thành công với PostgreSQL local, và 20/20 test bảo mật company đạt. Việc đổi tên cần được đối chiếu lịch sử Flyway trước khi áp dụng ở database đã từng chạy một trong hai migration `V11`.

## Chạy lại

```powershell
# Build và cài artifact dùng chung trước khi chạy bộ test theo module
mvn -f server/pom.xml install -DskipTests
.\scripts\nt08\test-security.ps1
.\scripts\nt08\test-security.ps1 -Bugs

# Mặc định All chạy toàn bộ smoke khi máy chạy được đủ service
.\scripts\nt08\smoke-roles.ps1

# Máy hạn chế RAM có thể chạy hai đợt với các service tương ứng
.\scripts\nt08\smoke-roles.ps1 -Phase Core
.\scripts\nt08\smoke-roles.ps1 -Phase Extended
```

Core cần identity, profile, company, recruitment, gateway và hạ tầng. Extended cần identity, assessment, learning, ai, gateway và hạ tầng. Hai đợt lặp kiểm đăng nhập mentor và admin. Các bước có ghi thất bại trong báo cáo cần được sửa và kiểm lại trước khi nghiệm thu sản phẩm đạt toàn bộ tiêu chí.

Các nhóm kiểm thử theo kế hoạch NT-08 đã được thực hiện và có kết quả lưu lại. Mục tiêu tải và các assertion của nhóm lỗi vẫn chưa đạt. 12 lỗi đã biết tiếp tục mở; xung đột migration phát hiện trong phiên này đã được xử lý để backend khởi động và bộ kiểm thử chạy được.
