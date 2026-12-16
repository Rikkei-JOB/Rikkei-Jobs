# UT-05 Recruitment Report Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cho HR và STAFF xem, lọc và xuất báo cáo khối lượng tuyển dụng theo kỳ cùng tỷ lệ chuyển đổi theo từng cặp bước.

**Architecture:** Gateway chuyển hai endpoint vào `recruitment-service`. Service này áp quyền và tổng hợp mốc hồ sơ bằng SQL, lấy lượt xem từ `company-service` và lấy tập ứng viên theo khóa từ `profile-service`. JSON và Excel dùng chung kết quả tổng hợp, frontend dùng cùng bộ lọc cho cả hai.

**Tech Stack:** Java 21, Spring Boot, Maven, PostgreSQL, Flyway, Apache POI, Next.js, React, TypeScript, Node.js 24 và Playwright.

**Spec:** [Thiết kế UT-05](../specs/2026-12-16-ut05-recruitment-report-design.md).

## Global Constraints

- Làm trên checkout cô lập từ `test`, đặt tên nhánh `feature/UT-05-recruitment-report` theo quy ước CI của repo. Commit theo Conventional Commits.
- Ngày theo `Asia/Ho_Chi_Minh`. Mặc định 30 ngày gồm hôm nay. Dùng khoảng thời gian nửa mở. Trả 400 nếu ngày không hợp lệ hoặc chỉ có một đầu kỳ.
- HR lấy công ty theo phiên đăng nhập và tài khoản HR còn hiệu lực. Bỏ qua bộ lọc công ty và khóa từ HR. STAFF có cả ba bộ lọc.
- Mỗi service truy vấn schema của mình. DB dùng migration mới nếu cần index. Kiểm tra số migration trên nhánh mới nhất trước khi tạo.
- Báo cáo cho kỳ rỗng trả 0 ở số đếm, `null` ở tỷ lệ có mẫu 0 và đầy đủ ngày. Tỷ lệ chuyển đổi hồ sơ dùng thang 0–100. Đơn/100 lượt xem có thể vượt 100.
- Excel gồm đúng **Tổng quan**, **Theo JD**, **Theo doanh nghiệp**. PR nháp vào `test`, tiêu đề bắt đầu bằng `[UT-05]`.
- Đường dẫn Java dưới đây tính từ `src/main/java/com/rikkei/jobs/<domain>/` hoặc `src/test/java/com/rikkei/jobs/<domain>/` của module ghi trong từng task.

## Review Focus

- HR A gửi filter công ty B, JD B và khóa. JSON và XLSX giữ phạm vi A và JD ngoài phạm vi cho kết quả rỗng → Task 3.
- Lần gửi offer lại và bước tiếp theo sau ngày `to`. Số báo cáo giữ đúng thời điểm lần đầu → Task 2.
- Ngày đổi theo giờ Việt Nam và lượt xem ẩn danh khi lọc khóa → Tasks 1–2.
- JD chỉ có lịch sử hồ sơ hoặc chỉ có lượt xem. Hai nhóm đều xuất hiện và tổng đúng → Task 3.
- Kỳ rỗng và nguồn nội bộ lỗi. UI hiển thị trạng thái khác nhau, export không dùng bộ lọc chưa áp dụng → Tasks 3–4.

### Task 1 · Nguồn lượt xem và bộ lọc khóa

**Files:** Trong company, tạo `controller/InternalRecruitmentViewsController.java`, `repository/RecruitmentViewQuery.java`, `InternalRecruitmentViewsApiTest.java`. Trong profile, tạo `controller/InternalRecruitmentCourseController.java`, `InternalRecruitmentCourseApiTest.java` và sửa `repository/CandidateProfileRepository.java`. Dùng quy ước security của các internal controller hiện có.

**Interfaces:** `GET /internal/profiles/recruitment-course?courseName=` trả `{userIds: UUID[]}`. `POST /internal/jobs/recruitment-views` nhận `{startInclusive, endExclusive, companyId, jobId, candidateIds}`. `candidateIds` null nghĩa là không áp bộ lọc khóa. Mảng rỗng cho kết quả rỗng. Response là danh sách `{day, companyId, companyName, jobId, jobTitle, views}` nhóm theo ngày và JD. `day` là ISO date theo giờ Việt Nam.

- [ ] Viết `InternalRecruitmentCourseApiTest` kiểm tra tên khóa khác hoa thường, khoảng trắng ở tham số, khóa vắng và quyền internal. Viết `InternalRecruitmentViewsApiTest` với hai công ty, lượt xem ẩn danh và timestamp ngay hai bên mốc 17:00 UTC. Khẳng định mỗi lượt thuộc đúng ngày Việt Nam, null bao gồm lượt ẩn danh và lọc ID loại lượt ẩn danh.
- [ ] Chạy `mvn -f server/pom.xml -pl services/company-service,services/profile-service -am "-Dtest=InternalRecruitmentViewsApiTest,InternalRecruitmentCourseApiTest" -Dsurefire.failIfNoSpecifiedTests=false test`. Xác nhận test thất bại vì endpoint chưa tồn tại.
- [ ] Hiện thực hai endpoint với SQL tham số hóa, khóa internal theo mẫu repo và phép nhóm trong DB. Tái sử dụng `idx_job_views_job_viewed` nếu kế hoạch truy vấn phù hợp. Kiểm tra phép nhóm ngày bằng PostgreSQL nếu test mặc định của company dùng H2.
- [ ] Chạy lại lệnh test của task và commit `feat(UT-05): aggregate recruitment views and course membership`.

### Task 2 · Truy vấn phát sinh và chuyển đổi hồ sơ

**Files:** Trong recruitment, tạo `report/RecruitmentReportQuery.java`, `report/RecruitmentReportFilter.java`, `report/RecruitmentReportResponse.java`, `report/RecruitmentReportRepository.java`, `RecruitmentReportRepositoryIntegrationTest.java`. Migration dự kiến `db/migration/V20__recruitment_report_indexes.sql` nếu cần theo `EXPLAIN`.

**Interfaces:** `RecruitmentReportFilter` chứa ngày lịch, thời điểm biên, ID công ty và JD, cùng danh sách ứng viên nullable. `RecruitmentReportRepository.countActivity(filter)` trả nhóm ngày/JD/công ty với bốn số hồ sơ. `countConversions(filter)` trả `{fromStep,toStep,numerator,denominator}` cho ba cặp hồ sơ. `RecruitmentReportResponse` định nghĩa `totals`, `funnel`, `conversions`, `byJob`, `byCompany`, `byDay`. Các cột số là `views`, `applications`, `interviews`, `offers`, `hires` kiểu `long`. Step dùng `VIEW`, `APPLICATION`, `INTERVIEW`, `OFFER`, `HIRED`. `rate` là số thập phân nullable, `unit` là `PERCENT` hoặc `APPLICATIONS_PER_100_VIEWS`.

- [ ] Viết `RecruitmentReportRepositoryIntegrationTest` trên PostgreSQL với 2 đơn trong kỳ, 5 phỏng vấn trong kỳ và 1 hồ sơ chung. Khẳng định `interviews = 5` và cặp ứng tuyển/phỏng vấn có tử 1, mẫu 2. Thêm offer lần đầu trước kỳ và gửi lại trong kỳ, mốc đúng biên ngày, hồ sơ đi tiếp sau `to`, nhiều lần nộp hợp lệ và tập ứng viên rỗng.
- [ ] Chạy `mvn -f server/pom.xml -pl services/recruitment-service -am -Dtest=RecruitmentReportRepositoryIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test` để xác nhận truy vấn còn thiếu.
- [ ] Hiện thực SQL tham số hóa. Chọn hồ sơ theo phạm vi, lấy `MIN(created_at)` trên lịch sử tương ứng từng trạng thái trước khi lọc kỳ. Trong truy vấn phát sinh, ghép các mốc bằng `UNION ALL` rồi `GROUP BY`. Dùng tổng hợp có điều kiện cho mẫu và tử chuyển đổi. Chọn tên snapshot mới nhất theo `created_at, id` khi cần tên dự phòng.
- [ ] Kiểm tra `EXPLAIN` trên PostgreSQL cho cả phạm vi một công ty và STAFF. Bổ sung index cho đường truy vấn thực sự cần. Chạy lại test và commit `feat(UT-05): aggregate application activity and conversions`.

### Task 3 · Quyền, API, Excel và OpenAPI

**Files:** Trong recruitment, tạo `report/RecruitmentReportService.java`, `report/RecruitmentReportWorkbook.java`, `client/RecruitmentViewReportClient.java`, `client/RecruitmentCourseReportClient.java`, `controller/RecruitmentReportController.java`, `RecruitmentReportApiTest.java`. Sửa `pom.xml`, `src/main/resources/application.yml`, gateway `src/main/resources/application.yml` và tạo `docs/api/ut05-openapi.yaml`.

**Interfaces:** `RecruitmentReportQuery` chứa `from,to,companyId,jobId,courseName`. `RecruitmentReportService.generate(query, principal)` trả `RecruitmentReportResponse` cùng bộ lọc hiệu lực để xuất file. `RecruitmentReportWorkbook.write(report)` trả byte XLSX. Gateway công bố `GET /api/v1/reports/recruitment` và `GET /api/v1/reports/recruitment/export`.

- [ ] Viết `RecruitmentReportApiTest` với STAFF, HR A, HR không hiệu lực và vai trò khác. Kiểm tra 10/5/3/1/0, tỷ lệ 50/60/33.33/0, mặc định 30 ngày với clock cố định, ngày lỗi 400, JD chỉ có view, JD chỉ có hồ sơ, nguồn bắt buộc lỗi, kỳ rỗng và đáp ứng của cả hai endpoint khi HR A truyền companyId B hoặc JD B. Đọc bytes bằng POI và so tên sheet, số, ô trống với JSON.
- [ ] Chạy `mvn -f server/pom.xml -pl services/recruitment-service -am -Dtest=RecruitmentReportApiTest -Dsurefire.failIfNoSpecifiedTests=false test` để xác nhận chưa có endpoint.
- [ ] Áp phạm vi trước khi gọi nguồn hoặc truy vấn. Dùng mẫu xác thực HR hiện có, giữ quy ước HTTP error của gateway. Ghép ID, thêm ngày thiếu, tính số tổng, tỷ lệ và breakdown. Dùng tên hiện hành từ company cho JD có dữ liệu và lấy metadata theo lô cho JD chỉ có hồ sơ. Giữ tên snapshot khi metadata xác nhận JD cũ đã mất. Điền `funnel.rate` từ `conversions`, UI sẽ vẽ bằng `count`.
- [ ] Tạo XLSX từ đúng model đã tổng hợp. Từng sheet ghi giá trị số bằng ô numeric, format tỷ lệ trên cùng thang của JSON, ghi bộ lọc hiệu lực và `byDay` trong Tổng quan. Thêm route gateway và mô tả hai endpoint, auth, bộ lọc và ý nghĩa tỷ lệ vào OpenAPI.
- [ ] Chạy lại test và chạy kiểm thử gateway trên Compose. Xác nhận route JSON và XLSX qua gateway, Swagger thấy endpoint, header tải file đúng và internal routes không được gateway công bố. Commit `feat(UT-05): expose and export recruitment reports`.

### Task 4 · Màn hình báo cáo cho HR và STAFF

**Files:** Tạo `web/src/services/recruitment-report.service.ts`, `web/src/interface/recruitment-report.ts`, `web/src/app/components/recruitment/recruitment-report-page.tsx`, `web/e2e/ut05-recruitment-report.spec.ts`. Sửa `web/src/config/menu.ts` và thêm route cho báo cáo theo cách phân tuyến trong `web/src/app/(pages)/(app)/[role]/`.

**Interfaces:** `getRecruitmentReport(filters, signal?)` trả model đã mô tả ở Task 2. `downloadRecruitmentReport(filters)` tải blob từ route export với cùng query. Ngày gửi dạng `YYYY-MM-DD`. Input khóa dùng tên khóa và bỏ khoảng trắng hai đầu. Tái sử dụng API danh sách công ty và JD theo vai trò, thay danh sách JD khi đổi công ty.

- [ ] Viết Playwright kiểm tra STAFF thấy bộ lọc công ty, JD, khóa, HR chỉ thấy bộ lọc thuộc quyền, kỳ 30 ngày dùng đúng múi giờ, tổng 10/5/3/1/0, tỷ lệ `60% (3/5)`, kỳ rỗng, lỗi tải và query export bằng báo cáo đã áp dụng. Kiểm tra đổi công ty xóa JD không thuộc phạm vi mới.
- [ ] Chạy từ `web` với `npm run test:e2e -- e2e/ut05-recruitment-report.spec.ts` để xác nhận route hoặc tương tác còn thiếu.
- [ ] Thêm mục điều hướng và màn hình dùng thiết kế hiện có. Hiển thị 5 thẻ, phễu theo count, tỷ lệ theo cặp, biểu đồ ngày, bảng theo JD và export. Dùng định dạng số địa phương, nhãn có thể đọc ở màn hình hẹp và giá trị tỷ lệ rỗng bằng dấu gạch. Hủy hoặc bỏ kết quả request cũ khi bộ lọc thay đổi.
- [ ] Chạy lại Playwright, `npm run type-check`, `npm run lint` và `npm run build` từ `web`. Commit `feat(UT-05): add recruitment report dashboard`.

### Task 5 · Seed, xác minh tích hợp và PR

**Files:** Tạo `scripts/ut05/seed-recruitment-report.sql`, `docs/api/UT-05-recruitment-report.md` và ảnh nghiệm thu trong `docs/design/ut05-recruitment-report/` hoặc đính kèm trực tiếp vào PR.

- [ ] Tạo seed dev chạy lại được bằng UUID cố định trong phạm vi fixture. Có công ty A với 10/5/3/1/0, công ty B, hai khóa, lượt xem ẩn danh và một kỳ có 2 đơn cùng 5 lịch sử phỏng vấn. Hướng dẫn nạp trên DB dev và ghi ngày lọc, tài khoản mẫu đã có hoặc cách tạo quan hệ HR cho fixture.
- [ ] Chạy stack và nạp seed. Dùng STAFF và HR A xác minh report qua gateway, export thực, ngày rỗng, bộ lọc khóa, ngày biên và JD ngoài phạm vi HR. Mở XLSX và đối chiếu cả ba sheet với report. Chụp màn hình sau khi xác nhận số đúng.
- [ ] Ghi cách chạy, dữ liệu mẫu, kết quả thực tế, link OpenAPI và ảnh vào tài liệu. Chạy `git diff --check` và xác nhận trạng thái working tree dự kiến. Commit `docs(UT-05): document seed and report verification`.
- [ ] Push nhánh, mở PR nháp vào `test` với tiêu đề `[UT-05] Báo cáo tuyển dụng`. Đưa vào PR hướng dẫn chạy, seed, ảnh, OpenAPI và kết quả verify. Kiểm tra lại base, title và link PR trước khi bàn giao.
