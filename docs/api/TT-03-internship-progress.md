# TT-03 — Kết quả thực tập IOC trên hồ sơ và cổng doanh nghiệp

Đã triển khai DB queries, API, FE trên TT-01/TT-02. [OpenAPI](tt03-openapi.yaml), [request mẫu](TT-03-internship-progress.http), [thiết kế đã duyệt](../superpowers/specs/2026-12-12-tt03-internship-progress-design.md).

## Cách chạy bằng Docker Compose

Yêu cầu Docker, PowerShell 7, Node/npm; Java 21/Maven nếu chạy backend ngoài Docker. Không chạy seed trên dữ liệu production.

Từ thư mục gốc, chuẩn bị fixture riêng rồi dựng stack:

```powershell
npm ci --prefix web
./scripts/tt03/seed.ps1 -PrepareMockOnly
docker compose -f compose.yaml -f scripts/tt03/compose.fixture.yaml up -d --build
# Chờ các service healthy trước bước seed.
./scripts/tt03/seed.ps1
npm --prefix web run dev
```

Migration Flyway mới: assessment `V6__internship_batch_links.sql` thêm ánh xạ UUID DG-01 ↔ mã PM và index nhận xét. Thống kê dùng bảng TT-01, không có bảng sao chép hay job đồng bộ mới. Profile query COUNT/AVG/GROUP BY tuần trực tiếp PostgreSQL; danh sách task LIMIT/OFFSET. TT-02 batch progress dùng chung truy vấn tổng hợp.

Profile gọi assessment qua `ASSESSMENT_SERVICE_URL`, assessment gọi identity qua `IDENTITY_SERVICE_URL`; Compose đã cấu hình hostname nội bộ. Các lời gọi nội bộ dùng `INTERNAL_SERVICE_KEY` chung, timeout hữu hạn; không đưa key ra trình duyệt. Giữ giá trị thật ở môi trường, không commit secret.

Để chạy mock ngoài Docker, dùng `$env:MOCK_DATA_FILE=(./scripts/tt03/seed.ps1 -PrepareMockOnly)` rồi `npm --prefix mock start`. Override này được giữ khi /mock/reload; không sửa fixture TT-01 gốc. Seed kiểm tra mock đã dùng đúng fixture trước khi ghi dữ liệu.

Seed gọi seed TT-02, SSO dev, sync NT-05, publish/STAFF approve và DG-01 create/submit thực tế. Tạo CV demo nếu chưa có; lần chạy sau dùng lại, giữ ID và token. JWT phục vụ kiểm thử lưu ở `.runtime/tt03/sessions.json` đã git-ignore. Chỉ log thông tin demo và URL public; không log JWT. Tham số `-ApiUrl`, `-MockUrl`, `-DatabaseContainer`, `-Database`, `-DatabaseUser` hỗ trợ stack độc lập.

## Dữ liệu mẫu và kết quả mong đợi

| Tài khoản | Dữ liệu / quyền |
| --- | --- |
| candidate1@rikkeijobs.test / lms-sv-001 | IOC-JB-2026-09, công ty A, finalScore 8.5, 3 task 9/8/8.5, TB 8.50 |
| candidate3@rikkeijobs.test / lms-sv-003 | IOC-JB-2026-12, công ty B, finalScore null, nhãn “Đang thực tập”, 3 task nghiệm thu điểm 7/null/0, TB 3.50 |
| candidate2@rikkeijobs.test / lms-sv-002 | Chưa có thực tập IOC; vẫn ở hàng chờ TT-02 |
| hr1@rikkeijobs.test | Công ty A; xem candidate1 |
| hr2@rikkeijobs.test | Công ty B; xem candidate3, mở candidate1 trả 404 |
| mentor1@rikkeijobs.test / lms-mt-001 | Phạm Quốc Dũng; nhận xét mẫu SUBMITTED đúng kỳ candidate1 |

Mật khẩu HR dev: `Test@123`. CANDIDATE/MENTOR/STAFF dùng SSO mock theo README NT-01. Candidate3 có thêm task điểm 10 chưa có acceptedAt: không được đếm, không xuất hiện trong bảng nghiệm thu.

Biểu đồ candidate1 có 8 tuần từ 07/09/2026 đến 26/10/2026:

| weekStart | Số task |
| --- | ---: |
| 2026-09-07 | 0 |
| 2026-09-14 | 0 |
| 2026-09-21 | 1 |
| 2026-09-28 | 0 |
| 2026-10-05 | 1 |
| 2026-10-12 | 0 |
| 2026-10-19 | 1 |
| 2026-10-26 | 0 |

Task candidate3 có timestamp `2026-12-06T18:00:00Z` thuộc thứ Hai 07/12 tại Việt Nam. Số tuần của kỳ chưa chốt kéo dài đến ngày hiện tại; kết quả không bị cố định vào ngày viết tài liệu.

Ánh xạ demo tại assessment: `85000000-0000-0000-0000-000000000001` ↔ `IOC-JB-2026-09`. Kỳ thiếu ánh xạ hiện “Chưa liên kết nhận xét cho đợt này”; không tự gán nhận xét gần nhất của ứng viên. Với dữ liệu thực, nhập cặp định danh đã xác minh qua migration/SQL quản trị; chưa có UI quản lý mapping.

## API, quyền và giao diện

- GET `/api/v1/profiles/{userId}/internships/{id}`: chính chủ hoặc hồ sơ PUBLIC có consent, kỳ phải thuộc userId. Task phân trang; summary/weekly bao phủ toàn kỳ.
- GET `/api/v1/companies/me/interns/{userId}`: HR công ty của placement PLACED, chỉ đúng đợt được ghép. PUBLIC không cấp thêm quyền quản lý cho HR khác; CANCELLED trả 404.
- GET `/api/v1/profile/public/{token}` bổ sung `iocInternships`; giữ dữ liệu Portfolio cũ.
- GET `/api/v1/profile/public/{token}/internships/{id}`: token + PUBLIC + consent + Portfolio IOC visible. Không trả email mentor, email/phone ứng viên hoặc UUID chủ hồ sơ. Rút công khai hoặc ẩn Portfolio làm chi tiết trả 404; no-store.
- Nội bộ: POST `/internal/internships/detail`, POST `/internal/internships/feedback`, POST `/internal/users/mentor-names`. Xem OpenAPI/request mẫu; không đi qua gateway.

Danh sách kỳ TT-01 bổ sung status, verifiedSource và provisionalScore. Nguồn “Đã xác thực từ lms-pm” xác nhận dữ liệu đồng bộ, không đồng nghĩa đã hoàn thành kỳ. Thiếu finalScore hiển thị “Đang thực tập”, còn điểm trung bình task không có điểm hợp lệ hiện “Chưa có điểm”; số 0 vẫn là điểm hợp lệ.

HR detail phân biệt NOT_SYNCED (chưa có snapshot) và UNAVAILABLE (profile lỗi), không biến lỗi thành 0 task. Assessment lỗi chỉ làm phần nhận xét UNAVAILABLE; task/điểm vẫn xem được. Chỉ lấy overallComment của phiếu SUBMITTED, INTERNSHIP, đúng user và đợt; không đưa bản nháp/điểm tiêu chí ra TT-03.

Mở `/candidate/profile`, `/profile/{userId}`, `/p/{token}` để xem thẻ và hộp task; HR mở `/hr/interns` rồi chọn ứng viên để xem `/hr/interns/{userId}`. Biểu đồ có số liệu dạng bảng mở rộng cho bàn phím/trình đọc màn hình. Trang token dùng tên mentor, không dùng email làm fallback. Projection IOC công khai che email và số điện thoại định dạng phổ biến trong tên task, nhận xét và metadata tự do; giữ nguyên nội dung ở nguồn/hồ sơ đăng nhập. Nhận xét chỉ có tab/xuống dòng bị bỏ qua, không làm ẩn các nhận xét hợp lệ khác.

## Kiểm chứng đã chạy

Backend: Java 21, Maven 3.9.9, PostgreSQL 16 qua Testcontainers cho thống kê và recruitment; H2 cho các suite API hiện có. Toàn bộ suite của gateway, identity, profile, company, assessment, recruitment đã được chạy. Kết quả sáu module: **1.833 test, 0 failure, 0 error, 1 skip có sẵn**. Đã package thành công toàn bộ sáu module; production build frontend cũng qua. Kiểm thử HTTP mới chạy service client qua HTTP thật với response lỗi/sai cấu trúc, bảo đảm nhận xét UNAVAILABLE thay vì làm hỏng cả detail.

```powershell
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,services/assessment-service,services/recruitment-service,api-gateway -am test
npm --prefix mock test
npm --prefix web run type-check
npm --prefix web run lint
npm --prefix web run test:e2e -- tt03-internship-progress.spec.ts tt01-ioc-internships.spec.ts tt02-internship-placements.spec.ts --workers=2
npx --yes @redocly/cli lint docs/api/tt03-openapi.yaml
```

Kết quả: mock 25/25; Playwright fixture TT-01/02/03 34/34; type-check qua; eslint 0 errors, một warning có sẵn ở commitlint.config.mjs. OpenAPI hợp lệ, còn warning metadata license và URL localhost phục vụ dev.

Đã chạy seed lặp, đối chiếu SQL và API: 2 placement, 2 kỳ, 1 CV demo, 1 phiếu đánh giá; không nhân bản khi chạy lại. Kiểm thử trình duyệt live qua gateway với stack DB riêng xác nhận 5/5 luồng: hồ sơ cá nhân; token ẩn danh; biểu đồ 8 tuần khớp seed và hr2→candidate1=404; kỳ chưa chốt; withdraw thu hồi quyền token rồi publish/approve phục hồi.

Chạy lại live trên stack mặc định:

```powershell
$env:TT03_LIVE='1'
$env:TT03_API_URL='http://localhost:8080/api/v1'
$env:TT03_MOCK_URL='http://localhost:9000'
$env:PLAYWRIGHT_PORT='3101'
$env:TT03_WEB_URL='http://localhost:3101'
$env:NEXT_PUBLIC_API_URL=$env:TT03_API_URL
# Gateway WEB_BASE_URL phải cho phép origin http://localhost:3101 khi dùng cổng test.
npm --prefix web run test:e2e -- tt03-live.spec.ts --workers=1
```

Live test chỉ bật khi TT03_LIVE=1, đọc JWT runtime từ seed; không gọi production. Phải khởi động gateway với WEB_BASE_URL khớp origin test. Ảnh dưới đây được chụp từ backend/DB thật ở các chiều rộng 1440/768/360, không từ route fixture.

## Ảnh nghiệm thu

![Thẻ trên hồ sơ cá nhân](../screenshots/TT-03/candidate-1440.png)
![Task công khai và tên mentor](../screenshots/TT-03/public-tasks-1440.png)
![Biểu đồ HR khớp seed](../screenshots/TT-03/hr-progress-1440.png)
![Đợt đang thực tập trên mobile](../screenshots/TT-03/hr-pending-360.png)

Các bản tablet/mobile và hộp task cá nhân nằm trong [thư mục TT-03](../screenshots/TT-03/).
