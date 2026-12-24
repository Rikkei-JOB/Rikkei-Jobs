# TT-01 — Thực tập IOC, Portfolio và bằng chứng kỹ năng

## Phạm vi

Dữ liệu PM đi qua luồng đồng bộ NT-05 trong profile-service, cùng transaction và khóa hồ sơ. Kỳ chưa có điểm vẫn có thông tin thực tập/task/Portfolio. Chỉ kỳ có finalScore hợp lệ và topicCode mới là nguồn bằng chứng xác minh; HS-01 chuẩn hóa điểm đúng một lần từ thang 10 sang 100.

Nhánh: feature/TT-01-ioc-internships; base/PR target: test.

## Chạy và xem

Chạy stack theo README, dùng mock/data.json mới nhất, rồi đăng nhập candidate1 qua LMS. Sau khi build lại profile-service/mock, STAFF dùng màn Đồng bộ dữ liệu hoặc POST /api/v1/staff/sync/{userId}. Mở /candidate/profile, khối Thực tập IOC nằm trước Portfolio. ON_OPEN hiện có tiếp tục đồng bộ nền; nút Tải lại đọc dữ liệu đã lưu. Nếu đồng bộ nền chưa xong, tải lại sau khi hoàn tất để thấy dữ liệu mới.

candidate1 (lms-sv-001) có IOC Java Backend 09/2026, Nhóm 2, đề tài Hệ thống đặt lịch phòng họp, mentor1@rikkeijobs.test, điểm 8.5/10 và 3 task nghiệm thu. candidate2 chưa thực tập. UUID user thật lấy từ identity, không dùng LMS ID thay UUID trên API hồ sơ.

## API và quyền

OpenAPI chuẩn: [tt01-openapi.yaml](tt01-openapi.yaml). Request thủ công: [TT-01-internships.http](TT-01-internships.http).

| API sau /api/v1 | Quyền và kết quả |
| --- | --- |
| GET /profiles/me/internships | CANDIDATE đọc của mình, có thể kích hoạt ON_OPEN nền |
| GET /profiles/{userId}/internships | Chủ hồ sơ hoặc người đã đăng nhập xem hồ sơ PUBLIC có consent còn hiệu lực |
| Không có token | 401 |
| Vai trò khác gọi /me | 403 |
| Xem hồ sơ riêng/chưa consent/đã rút consent | 404 |
| Chưa có kỳ | 200 [] |

Response: id, batchId, batchName, groupName, topicName, mentorEmail, startDate, endDate, finalScore nullable, acceptedTaskCount, syncedAt. Sắp xếp startDate giảm dần, ngày null cuối, id phá hòa. Không trả payload hay task chi tiết. Giao diện phân biệt loading, lỗi có thể thử lại và danh sách rỗng.

## Đồng bộ và dữ liệu

Migration V21__ioc_internships.sql tạo profile.internships và profile.internship_tasks, thêm portfolio_projects.ioc_role_customized và mapping PM/JAVA_BACKEND → JAVA, SPRING_BOOT, SQL, mỗi mapping weight=1 theo cơ chế HS-01.

- Khóa kỳ: UNIQUE(user_id,batch_id); khóa task: UNIQUE(internship_id,external_task_id); Portfolio tiếp tục dùng UNIQUE(user_id,internship_id). Không thay ID khi đồng bộ lại.
- Mock bổ sung topicCode và taskId ổn định. Đổi tên đề tài/task không đổi mã. PM source_key giữ <lmsUserId>:<batchId>, source_code chuyển sang topicCode.
- finalScore/acceptedScore nullable, khi có phải là số 0–10. acceptedAt hợp lệ là căn cứ đếm task nghiệm thu. Điểm task không thay điểm cuối kỳ.
- Mỗi kỳ có đề tài tạo một Portfolio IOC, tên là topicName, role mặc định “Thực tập sinh – <groupName>”. Chưa có đề tài thì hoãn tạo Portfolio.
- Đồng bộ cập nhật tên/ngày/vai trò mặc định, giữ description, visible, thứ tự và media. Sau khi ứng viên sửa role, kể cả xóa rỗng, không ghi đè role nữa. Khóa dòng Portfolio dùng chung với PUT để giữ chỉnh sửa đồng thời.
- Danh sách task là snapshot đầy đủ cho từng kỳ được trả về: upsert theo taskId, xóa task không còn. Task thiếu taskId bị bỏ qua và ghi log; snapshot có task thiếu ID không được dùng để xóa các task cũ đã biết. Bản ghi/task sai cấu trúc, mã trùng, điểm hoặc ngày không hợp lệ làm lần sync thất bại và rollback.
- Kỳ vắng khỏi response không tự bị xóa: nguồn chưa có hợp đồng xóa kỳ. Lỗi một nguồn giữ nguyên toàn bộ dữ liệu lần thành công trước.
- Kỳ có điểm và mã đề tài tạo/cập nhật external_records PM, verified=true. Thiếu mapping vẫn giữ thông tin kỳ/Portfolio nhưng không tạo bằng chứng kỹ năng.
- Rút finalScore hoặc topicCode làm external_record tương ứng verified=false; recomputeSkills loại bằng chứng cũ. Thu hồi theo toàn bộ source_key, nên các mã đợt có cùng hậu tố không ảnh hưởng nhau.
- recorded_at dùng acceptedAt mới nhất, rồi endDate; thiếu cả hai thì dùng lần đầu đồng bộ điểm chốt và giữ mốc đó khi sửa điểm. Không làm mới giả tuổi bằng chứng qua từng lần đồng bộ.
- Manual override của STAFF vẫn thắng điểm nguồn khi tính kỹ năng. internships.final_score phản ánh mock; vì vậy hai điểm có thể khác nhau sau phúc khảo. Override không tự xác minh kỳ đang chờ chốt.
- sync_runs counts giữ nghĩa đếm external_records; kỳ chưa chốt được tính skipped đối với bằng chứng nhưng vẫn được lưu vào internships.

## Chuyển tiếp HS-03 và HS-01 seed

Không còn tạo dự án IOC tạm trong ProfileDemoDataSeeder. Nếu candidate1 đã có dự án gắn internshipId 30000000-0000-0000-0000-000000000001, lần đồng bộ IOC-JB-2026-09 đầu tiên dùng lại UUID đó, giữ project ID, mô tả, hiển thị, thứ tự và ảnh. Role khác giá trị seed “Backend Developer” được giữ như chỉnh sửa của ứng viên.

Bản ghi PM task seed HS-01 chính xác có sourceRef IOC-JB-2026-09-task-api của lms-sv-001 được ngừng xác minh khi đợt thật được đồng bộ, để tránh tính hai nguồn cho cùng kỳ demo. Không thay các bằng chứng LMS/EXAM/MENTOR hoặc PM khác. Bản ghi PM đã đồng bộ trước TT-01 chuyển từ batchId sang topicCode trong lần sync thành công tiếp theo.

## Kiểm chứng

Các kiểm thử tích hợp dùng Spring Boot/MockMvc, database H2 và HTTP mock PM thật trong tiến trình test. Mock trả được điểm thay đổi, pending, dữ liệu sai và lỗi 503.

- IocInternshipSyncTest: 15 ca, gồm điểm 8.5 → 9 tạo bằng chứng 85 → 90, pending/chốt/rút điểm, đề tài thiếu/chưa mapping, task đổi tên/xóa/chưa nghiệm thu, rollback, timestamp ổn định, sync đồng thời, mã A/B:A, override STAFF, riêng tư/consent và chuyển seed.
- Toàn profile-service: 241 ca, 0 failure/error, 1 skip của SkillProfileReadConsistencyTest do thiếu HS01_TEST_DB_URL; common-core chạy kèm.
- Mock: 22/22.
- Playwright TT-01 và HS-02 liên quan: 23/23; riêng TT-01 9/9. Kiểm tra ảnh 360px, 768px, 1440px và nội dung dài.
- TypeScript, ESLint các file đổi và production build đã qua.
- PostgreSQL riêng tt01_ioc_verify_20261205: migration V21 chạy thật; profile-service :18082 gọi mock :19000. Postman collection thực thi 10 request/10 assertion: sync hai lần, ID kỳ/Portfolio ổn định, task count, 3 bằng chứng thang 85, hồ sơ riêng 404, candidate2 rỗng và thiếu token 401. Không gọi hệ thống PM thật.

Lệnh có thể chạy lại từ root (Maven cần trên PATH, hoặc dùng .runtime/tooling/apache-maven-3.9.9/bin/mvn.cmd trên máy hiện tại):

~~~powershell
mvn -f server/pom.xml -pl services/profile-service -am test
npm test --prefix mock
npm run type-check --prefix web
npm run build --prefix web
npm run test:e2e --prefix web -- tt01-ioc-internships.spec.ts hs02-profile.spec.ts hs02-phase2.spec.ts hs02-phase3.spec.ts --workers=2
postman collection lint postman/collections/tt01-ioc
postman spec lint docs/api/tt01-openapi.yaml --issueType=syntax
postman collection run postman/collections/tt01-ioc -e <local.environment.yaml> --no-report-events --output .runtime/tt01-postman-report
~~~

Collection v3: [postman/collections/tt01-ioc](../../postman/collections/tt01-ioc/.resources/definition.yaml). Cung cấp baseUrl, candidateId, candidateToken, candidate2Token, staffToken, viewerToken trong environment riêng, không commit JWT. Collection này giả định fixture chuẩn 8.5/3 task và hồ sơ candidate1 PRIVATE. Các thay đổi điểm và lỗi nguồn được kiểm trong IocInternshipSyncTest.

CLI Postman 1.97.2 chạy local, không upload kết quả. Khởi tạo workspace bị từ chối vì CLI không nhận ra đường dẫn spec của repo; giữ nguyên binding/tài nguyên hiện có. Không có phiên đăng nhập nên không tra cứu Context Graph/consumer ngoài repo hoặc chạy governance lint; syntax lint và collection lint dùng local.

Bằng chứng local: .runtime/tt01-baseline-clean.log, tt01-red.log, tt01-review-red.log, tt01-backend-verified.log, tt01-final-package-tests.log, tt01-package-final.log, tt01-ui-regression.log, tt01-mock-final.log, tt01-build.log, tt01-types-final.log, tt01-lint.log, tt01-postman-verified.log, tt01-postman-final-report và tt01-ioc-{360,768,1440}.png. Những artifact này được git-ignore.
