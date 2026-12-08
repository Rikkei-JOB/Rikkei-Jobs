# TT-02 — Ghép thực tập

Nhánh `feature/TT-02-internship-placements`, PR base `test`. Thiết kế: [spec](../superpowers/specs/2026-12-08-tt02-internship-placements-design.md). Hợp đồng: [OpenAPI](tt02-openapi.yaml), [API nội bộ](tt02-internal-openapi.yaml), [mock](../mock-contract.md).

## Chạy và seed

Từ root, với Docker Desktop, Node và Java 21/Maven theo README:

```powershell
docker compose up -d --build
./scripts/tt02/seed.ps1
npm ci --prefix web
npm run dev --prefix web
```

Chờ các service healthy trước khi seed. Seed chỉ dùng dev/test; chạy lại không tạo trùng JD/application. Nó tạo JD A/B riêng mã `82000000-...-0001/0002`, application `83000000-...-0001` đến `0004`, tra UUID người dùng thật theo email. Sau đó gọi API STAFF để tạo placement, không chèn placement trực tiếp bỏ qua PM.

| Tài khoản / dữ liệu | Trạng thái demo |
| --- | --- |
| candidate1, Công ty A | HIRED, ghép IOC-JB-2026-09; có snapshot tiến độ sau đồng bộ TT-01 |
| candidate2, Công ty A | HIRED, chờ ghép IOC-JB-2026-12 |
| candidate3, Công ty B | HIRED, ghép IOC-JB-2026-12 |
| candidate3, JD A | OFFER; ghép JD A phải 409 |
| staff1@rikkeijobs.test | Đăng nhập LMS, mở `/staff/internship-placements` |
| hr1@rikkeijobs.test | Đăng nhập email, mật khẩu demo `Test@123`, mở `/hr/interns` |

CV trên các application demo chỉ là placeholder phục vụ TT-02, không dùng để demo xuất CV. Script không đổi khóa công ty/HR hiện có. Nếu Công ty B đang LOCKED, hr2 vẫn bị chặn đúng quy tắc hệ thống. Seed không thay fixture kỳ/task TT-01 hoặc trạng thái đơn cũ ngoài các ID TT-02.

Để có tiến độ candidate1: dùng màn Đồng bộ dữ liệu của STAFF hoặc POST `/api/v1/staff/sync/{userId}` rồi tải lại màn HR. Tiến độ ghép theo đúng userId + batchId, không lấy kỳ gần nhất thay thế. Lần ghép mới chưa có snapshot hiển thị “Chưa đồng bộ tiến độ”; lỗi profile-service hiển thị “Tiến độ tạm thời không khả dụng”.

## Cấu hình và migration

- company V11: `preferred_batch`, `duration_weeks` nullable, thời lượng nguyên dương.
- recruitment V15: `internship_placements`, FK application, unique partial index một PLACED/user, dấu vết đặt/hủy.
- `LMS_PM_URL` mặc định local `http://localhost:9000`; Compose đặt `http://mock:9000`, có thể override `DOCKER_LMS_PM_URL`.
- `LMS_SERVICE_KEY` mặc định dev `dev-key`, chỉ backend sử dụng. API nội bộ dùng `INTERNAL_SERVICE_KEY` và các override service hiện có.
- Gateway chuyển route cụ thể `/companies/me/interns` tới recruitment trước `/companies/**` của company; không mở `/internal/**` ra gateway.

## Hành vi

STAFF chỉ ghép JD INTERNSHIP APPROVED với đơn HIRED đúng JD. Một ứng viên có tối đa một placement PLACED trên toàn hệ thống. Request lặp khi đang PLACED trả 409. Muốn chuyển doanh nghiệp/đợt phải hủy trước.

Backend lấy LMS ID từ identity; gọi PM với batchId trên path, body `{lmsUserId}` và X-Service-Key. Chỉ lưu sau response đúng ID hoặc PM trả chính xác `409 ALREADY_MEMBER`. PM 404 báo 400, lỗi mạng/5xx/phản hồi không hợp lệ báo 503, không lưu placement.

PM và DB không có transaction chung: nếu PM đã nhận nhưng response bị mất hoặc DB lỗi, client nhận lỗi và chưa có placement; thử lại được phục hồi bằng ALREADY_MEMBER. Sau khi mock sẵn sàng trở lại, có thể thử lại request. Không báo thành công trước response.

Hủy chỉ CANCELLED placement, giữ nguyên thành viên IOC/task/mentor/điểm. Hủy lặp giữ nguyên cancelledBy/cancelledAt lần đầu. HR không thấy placement bị hủy; STAFF giữ lịch sử. Điểm tạm là trung bình accepted_score của task có accepted_at và điểm, thang 10, HALF_UP hai số thập phân. Task nghiệm thu chưa có điểm vẫn được đếm, không có điểm hợp lệ trả null; finalScore không tham gia phép tính.

## Kiểm tra có thể chạy lại

```powershell
npm test --prefix mock
mvn -f server/pom.xml -pl services/company-service,services/profile-service,services/recruitment-service -am test
npm run type-check --prefix web
npm run build --prefix web
npm run test:e2e --prefix web -- tt02-internship-placements.spec.ts tt02-job-metadata.spec.ts tt01-ioc-internships.spec.ts --workers=2
./scripts/tt02/verify.ps1 -TestMockDown
```

Máy hiện tại có Maven ở `.runtime/tooling/apache-maven-3.9.9/bin/mvn.cmd`. Test recruitment dùng PostgreSQL Testcontainers; Docker phải chạy. Có thể dùng database test riêng qua `UT01_TEST_DB_URL/USER/PASSWORD`; tuyệt đối không trỏ vào DB dev vì test xóa dữ liệu fixture. Script verify chạy trên seed dev: kiểm tra 409, pause mock/503/không lưu, unpause mock giữ nguyên thành viên, request PM đúng ID, hr1 không thấy placement B, hủy placement tạm sau kiểm tra. Nó không mở khóa công ty B. Không chạy TestMockDown trên môi trường dùng chung.

Bằng chứng trong phiên triển khai: mock 24/24; company 421/421; profile toàn suite thành công; recruitment toàn suite 327/327 trước bổ sung hai ca PostgreSQL về concurrency/isolation (targeted 4/4 sau bổ sung); frontend TypeScript và production build thành công; TT-01 + TT-02 e2e 12/12. Kết quả cuối sau review được ghi trong PR, phân biệt HTTP mock trong test, browser fixtures và stack dev thật.

## Ảnh giao diện

Ảnh dùng API fixtures demo trong Playwright, không phải tài khoản thật; script verify cung cấp bằng chứng API stack thật riêng.

![STAFF desktop](../design/tt02-internship-placements/staff-1440.png)
![HR desktop](../design/tt02-internship-placements/hr-1440.png)

[STAFF mobile](../design/tt02-internship-placements/staff-360.png), [STAFF tablet](../design/tt02-internship-placements/staff-768.png), [HR mobile](../design/tt02-internship-placements/hr-360.png), [HR tablet](../design/tt02-internship-placements/hr-768.png).

Stack Docker thật đã kiểm tra thêm: sync candidate1 HTTP 200, HR nhận đúng đợt IOC-JB-2026-09, mentor1@rikkeijobs.test, 3 task, điểm tạm 8.50, progressStatus AVAILABLE. Script verify với mock down đã chạy thành công; hr2 công ty B LOCKED bị từ chối 403 ACCOUNT_DISABLED đúng dữ liệu dev hiện có.

Review đã bổ sung regression: lựa chọn JD/đợt bị loại khi refresh; quay lại từ trang rỗng; đổi loại JD không bị trường ẩn chặn lưu; từ chối durationWeeks=1.5 trên POST/PUT; PM phải trả đúng 201 hoặc 409 ALREADY_MEMBER. Test phục hồi dùng HTTP PM có trạng thái và transaction PostgreSQL thật, gồm mất response sau khi nhận thành viên và trigger PostgreSQL từ chối INSERT sau khi PM thành công. Seed tái xác nhận thành viên PM cho placement cũ; verify dùng pause/unpause để không làm mất thành viên mock trong bộ nhớ.

Hai điểm nhỏ chưa xử lý: test Playwright thông thường vẫn ghi lại ảnh tài liệu; seed mới chỉ tạo placement đang hoạt động, bản CANCELLED mẫu xuất hiện sau khi chạy verify.

Kiểm tra cuối sau sửa review: company 422/422; profile 244 ca, 243 pass và 1 skip có sẵn (SkillProfileReadConsistencyTest thiếu HS01_TEST_DB_URL); recruitment 331/331; mock 24/24; TT-01 + TT-02 Playwright 15/15; TypeScript, lint file đổi và production build thành công. OpenAPI công khai 6 path / 7 operation, nội bộ 4 path; YAML và tham chiếu cục bộ đã được kiểm tra (không phải kiểm định OpenAPI đầy đủ).
