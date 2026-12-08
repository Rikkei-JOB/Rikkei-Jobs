# TT-02 Internship Placements Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** STAFF ghép ứng viên HIRED vào IOC; HR chỉ theo dõi placement hoạt động của công ty mình.

**Architecture:** recruitment-service sở hữu placement và điều phối PM đồng bộ trước khi lưu. company-service sở hữu JD, identity cung cấp LMS ID, profile-service cung cấp projection tiến độ theo cặp user/batch qua API nội bộ. Hủy chỉ liên kết doanh nghiệp; không xóa thành viên PM.

**Tech Stack:** Java/Spring Boot, JPA, Flyway/PostgreSQL, Express mock, Next.js/React Query/TypeScript, Playwright; dùng thư viện hiện có.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-08-tt02-internship-placements-design.md).

## Global Constraints

- Nhánh `feature/TT-02-internship-placements`; PR draft vào `test`, tiêu đề bắt đầu `[TT-02]`.
- Một ứng viên tối đa một placement PLACED trên toàn hệ thống; hủy trước khi đổi công ty/đợt.
- Hủy giữ thành viên/task/mentor/điểm IOC; lưu cancelledBy/cancelledAt và giữ nguyên khi hủy lặp.
- Chỉ PM 409 với code ALREADY_MEMBER được coi là bảo đảm thành viên thành công; các lỗi khác không lưu placement.
- Điểm tạm = trung bình accepted_score có accepted_at và accepted_score, thang 10, HALF_UP hai chữ số; không có điểm trả null.
- API công khai dưới `/api/v1`; JWT; lỗi `{code,message}`; phân trang page=1, size=20, max=100.
- Không đọc chéo schema; không đưa service key ra frontend; không giả lỗi nguồn thành danh sách rỗng hoặc tiến độ 0.
- Đọc web/AGENTS.md, DESIGN.md và tài liệu Next.js cục bộ trước sửa giao diện; giữ các file ngoài phạm vi như `.playwright-mcp/`.
- Mỗi task kiểm tra thất bại trước, triển khai tối thiểu, chạy lại và commit đúng file; không commit secret hoặc ảnh chứa thông tin thật.

## Review Focus

- Hai STAFF ghép cùng ứng viên vào hai JD khác nhau: chỉ một placement hoạt động (Task 4).
- PM đã nhận nhưng response bị mất hoặc DB commit lỗi: request không lưu; thử lại ALREADY_MEMBER phục hồi (Task 4).
- HR thay userId/jobId/companyId hoặc dùng HR bị khóa: không được đọc dữ liệu công ty khác (Task 5).
- Cùng ứng viên có nhiều kỳ và task điểm null: chỉ tổng hợp đúng kỳ, không dùng finalScore thay điểm tạm (Task 3).
- Danh sách đổi khi phân trang hoặc refresh sau ghép/hủy: số chờ và lựa chọn không giữ dữ liệu sai (Task 6).

## Task 1: Hợp đồng, danh mục đợt và PM mock

**Files:** sửa `docs/mock-contract.md`, `mock/server.js`, `mock/data.json`; tạo `mock/test/tt02-placements.test.js`, `docs/api/tt02-openapi.yaml`.

**Interfaces:** mock GET `/pm/batches` trả mảng `{batchId,batchName}` từ fixture, có X-Service-Key. Giữ POST members hiện tại. OpenAPI khai báo endpoint trong spec và các DTO dưới đây; bổ sung hợp đồng nội bộ ở task sở hữu.

- [ ] Viết test `listsBatchesWithServiceKey`: thiếu key=401; đúng key=200, batchId chuỗi không trùng, fixture hiện tại không đổi nghĩa. `addsMemberWithExactIds`: POST đợt hợp lệ với lms-sv-002=201, lần hai=409 ALREADY_MEMBER; user/đợt không có=404.
- [ ] Chạy `npm test --prefix mock`; test GET mới thất bại do route chưa có, xác nhận lỗi đúng nguyên nhân.
- [ ] Cập nhật contract trước code; thêm route GET tối thiểu và một đợt demo TT-02 riêng nếu cần. Không sửa fixture internship TT-01 để tạo sẵn thành viên TT-02. Viết OpenAPI request/response/status/auth/pagination cho toàn bộ API công khai.
- [ ] Chạy lại mock tests, kỳ vọng tất cả pass; kiểm tra không đổi các endpoint cũ.
- [ ] Commit `feat(TT-02): expose mock internship batch catalog`.

## Task 2: Metadata JD và ngữ cảnh doanh nghiệp

**Files:** company-service dưới `src/main/`: tạo `resources/db/migration/V11__internship_job_metadata.sql`; sửa `java/com/rikkei/jobs/company/entity/Job.java`, `dto/request/JobRequest.java`, `dto/response/JobResponse.java`, `service/impl/JobServiceImpl.java`, `controller/InternalJobController.java`; tạo `dto/response/InternshipJobContext.java`, `service/InternshipJobQueryService.java`. Test mới `src/test/java/com/rikkei/jobs/company/InternshipJobMetadataTest.java`.

**Interfaces:** `InternshipJobContext(UUID jobId, UUID companyId, String companyName, String title, String type, String status, String preferredBatch, Integer durationWeeks)`; GET `/internal/jobs/{jobId}/internship-context`; GET `/internal/jobs/internship-demands?page&size` chỉ INTERNSHIP APPROVED; POST `/internal/jobs/internship-contexts` nhận tối đa 100 UUID, trả context có tồn tại để làm giàu danh sách placement, kể cả JD đã đóng. Các endpoint bảo vệ X-Internal-Key theo pattern hiện có. Tra công ty HR qua client/lookup hiện có với userId xác thực, không tin companyId client gửi.

- [ ] Test round-trip preferredBatch/durationWeeks; null hợp lệ, durationWeeks=0/-1 hoặc batch trống/quá 100 ký tự bị 400; JD không INTERNSHIP không mang metadata có giá trị. Test list loại JD chưa APPROVED, lookup batch vẫn trả JD đã đóng, thiếu internal key=401.
- [ ] Chạy `mvn -f server/pom.xml -pl services/company-service -am test -Dtest=InternshipJobMetadataTest -Dsurefire.failIfNoSpecifiedTests=false`, kỳ vọng test mới fail.
- [ ] Thêm cột nullable và check SQL duration_weeks > 0 khi có; cập nhật mapping tạo/sửa/đọc và query không N+1. Không thay migration cũ. Giữ JobType.INTERNSHIP hiện có.
- [ ] Chạy lại test mới và toàn company-service, kỳ vọng pass.
- [ ] Commit `feat(TT-02): add internship job metadata and internal queries`.

## Task 3: Projection tiến độ TT-01 cho placement

**Files:** profile-service tạo `src/main/java/com/rikkei/jobs/profile/dto/InternshipProgressDtos.java`, `controller/InternalInternshipProgressController.java`, `service/InternshipProgressService.java`; sửa `repository/InternshipRepository.java`, `repository/InternshipTaskRepository.java` và cấu hình bảo vệ internal route tương ứng; tạo `src/test/java/com/rikkei/jobs/profile/InternshipProgressTest.java`.

**Interfaces:** POST `/internal/internships/progress` nhận `{items:[{userId:UUID,batchId:string}]}` tối đa 100 cặp, X-Internal-Key; trả `{items:[{userId,batchId,batchName,mentorEmail,acceptedTaskCount,provisionalScore,syncedAt,available}]}`. `InternshipProgressService.lookup(List<InternshipKey>) -> List<InternshipProgress>` giữ một kết quả mỗi cặp; chưa có snapshot: available=false, count=0, các field còn lại null.

- [ ] Test `averagesAcceptedScoredTasksOnly`: điểm 8 và 9 => 8.50; task nghiệm thu điểm null vẫn tăng count; task chưa nghiệm thu có điểm không tính. Test trung bình 8/8/9 => 8.33; không task có điểm => null; finalScore không tác động. Test user cùng nhiều kỳ không lẫn; nguồn không có snapshot; sai key=401, quá 100 cặp=400.
- [ ] Chạy `mvn -f server/pom.xml -pl services/profile-service -am test -Dtest=InternshipProgressTest -Dsurefire.failIfNoSpecifiedTests=false`, xác nhận fail vì thiếu API/service.
- [ ] Tổng hợp theo internshipId và ánh xạ đúng cặp trong read transaction nhất quán, BigDecimal/HALF_UP. Batch lookup, không gọi service công khai theo consent. Không đổi API TT-01 hiện có. Ghi hợp đồng nội bộ vào OpenAPI.
- [ ] Chạy lại test mới và toàn profile-service, kỳ vọng pass.
- [ ] Commit `feat(TT-02): provide internal internship progress projection`.

## Task 4: Ghép, khóa đồng thời và hủy

**Files:** recruitment-service tạo migration `src/main/resources/db/migration/V15__internship_placements.sql`; tạo trong `src/main/java/com/rikkei/jobs/recruitment/`: `entity/InternshipPlacement.java`, `repository/InternshipPlacementRepository.java`, `dto/InternshipPlacementDtos.java`, `service/InternshipPlacementService.java`, `controller/StaffInternshipPlacementController.java`, `client/InternshipPmClient.java`, `client/HttpInternshipPmClient.java`, `client/InternshipJobClient.java`, `client/HttpInternshipJobClient.java`, `client/LmsIdentityClient.java`, `client/HttpLmsIdentityClient.java`; sửa `repository/ApplicationRepository.java`, cấu hình HTTP timeout/URL/key theo pattern service. Tạo test `src/test/java/com/rikkei/jobs/recruitment/InternshipPlacementTest.java` và `InternshipPlacementConcurrencyTest.java`.

**Interfaces:** `place(UUID staffId, UUID jobId, UUID userId, String batchId) -> PlacementView`; `cancel(UUID staffId, UUID placementId) -> PlacementView`. PlacementView gồm id/jobId/userId/applicationId/batchId/status/placedBy/placedAt/cancelledBy/cancelledAt. `InternshipPmClient.ensureMember(String batchId,String lmsUserId) -> void`; `batches() -> List<BatchOption>`. Identity dùng GET `/internal/users/{id}/lms-identity` đã tồn tại, không thay CandidateIdentity hoặc lấy email làm LMS ID.

- [ ] Test chưa HIRED=409, PM không nhận request; sai JD type/status=409; ID không có=404; request hợp lệ gọi đúng batchId và body LMS ID rồi lưu 201. Test mock tắt/timeout/5xx=503 và repository không có placement; 409 không phải ALREADY_MEMBER không lưu; 201 sai ID không lưu; PM404=>400.
- [ ] Test hủy giữ dấu vết lần đầu, không gọi PM; ghép lại tạo id mới. Test PM nhận rồi mất response=>không lưu, retry ALREADY_MEMBER=>201. Ép DB lỗi sau PM success, rollback, retry=>chỉ một PLACED. Test cạnh tranh hai JD/cùng user và thay đổi HIRED đồng thời trên PostgreSQL thật.
- [ ] Chạy targeted tests để thấy fail trước implementation.
- [ ] Migration có FK application nội service, status/check timestamp và partial unique index user_id WHERE status='PLACED'. Khóa tất cả application của user theo thứ tự ổn định bằng SELECT FOR UPDATE trước kiểm tra HIRED/placement; tích hợp cùng cơ chế khóa của cập nhật trạng thái application để trạng thái không đổi giữa kiểm tra và commit. Không dùng khóa chỉ trên applicationId vì cùng user có thể có hai JD. PM timeout hữu hạn (connect 2s, read 5s), kiểm tra response, chỉ lưu sau thành công; không lưu application/placement khi lỗi. Ánh xạ lỗi đúng spec, không nuốt exceptions.
- [ ] Chạy `mvn -f server/pom.xml -pl services/recruitment-service -am test -Dtest=InternshipPlacementTest,InternshipPlacementConcurrencyTest -Dsurefire.failIfNoSpecifiedTests=false`; chạy PostgreSQL test không skip. Kiểm tra migration V15 và unique index trên PostgreSQL, không dựa H2 để kết luận đồng thời.
- [ ] Commit `feat(TT-02): place and cancel internship assignments safely`.

## Task 5: API đọc STAFF/HR và routing

**Files:** recruitment-service tạo `service/InternshipPlacementQueryService.java`, `controller/StaffInternshipDemandController.java`, `controller/CompanyInternController.java`, `client/InternshipProgressClient.java`, `client/HttpInternshipProgressClient.java` trong package gốc ở Task 4; mở rộng DTO/repository của Task 4. Sửa `server/api-gateway/src/main/resources/application.yml`; tạo `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/InternshipPlacementReadApiTest.java`.

**Interfaces:** public endpoints đã duyệt: GET `/staff/internship-demands`, `/{jobId}/candidates`, `/staff/internship-batches`, `/staff/internship-placements`, `/companies/me/interns`. Danh sách phân trang trừ batches trả mảng. DemandItem=context Task 2 + waitingCandidateCount; CandidateItem={applicationId,userId,fullName}; HR InternItem=PlacementView + fullName/companyId/jobTitle + progress Task 3. `progressStatus` = AVAILABLE/NOT_SYNCED/UNAVAILABLE; UNAVAILABLE có count/score null. STAFF history lọc status/jobId/userId; thứ tự placedAt desc,id; candidate fullName,userId; demand title,jobId.

- [ ] Test chỉ APPROVED INTERNSHIP và số HIRED chưa có PLACED; có demand count=0; hủy tăng lại số chờ; pagination/size sai=400/trang vượt=rỗng. Test STAFF-only và HR-only, thiếu JWT=401. hr1 thấy A, hr2 thấy B, companyId query giả không mở rộng quyền; account bị khóa dùng quy tắc hiện tại. JD đã đóng không làm mất interns đã ghép.
- [ ] Test profile lỗi: vẫn trả placement nhưng progressStatus=UNAVAILABLE và count=null; snapshot vắng=>NOT_SYNCED/count=0; chỉ gửi các cặp thuộc trang kết quả của công ty HR. Company/identity không xác minh quyền được=>fail closed, không trả dữ liệu.
- [ ] Chạy targeted test, xác nhận fail; triển khai batch enrichment, không phân trang danh sách nguồn trước rồi loại sai công ty/loại job gây thiếu total. Count/filter toàn bộ tập điều kiện trước phân trang; bổ sung query nội bộ nếu cần để đảm bảo nghĩa này.
- [ ] Route cụ thể `/api/v1/companies/me/interns` đứng trước route company rộng; thêm các route staff vào recruitment, không route `/internal/**` ra gateway. Kiểm tra request thật qua gateway đi đúng service.
- [ ] Chạy test mới và toàn recruitment-service; cập nhật OpenAPI đúng response cuối cùng.
- [ ] Commit `feat(TT-02): expose staff demand and company intern views`.

## Task 6: Giao diện STAFF, HR và form JD

**Files:** tạo `web/src/interface/internship-placement.ts`, `web/src/services/internship-placement.service.ts`, `web/src/app/components/internship-placements/staff-internship-placements.tsx`; thêm page `/staff/internship-placements` trong route group STAFF hiện có. Sửa `web/src/app/components/layout/staff-shell.tsx`, `web/src/app/components/hr-dashboard/hr-interns.tsx`, `web/src/app/components/job/job-form.tsx`, `web/src/interface/job.ts`; tạo `web/e2e/tt02-internship-placements.spec.ts`.

**Interfaces:** service methods `demands(params,signal)`, `candidates(jobId,params,signal)`, `batches(signal)`, `placements(params,signal)`, `place({jobId,userId,batchId})`, `cancel(id)`, `myInterns(params,signal)` dùng API client hiện có, DTO khớp Task 5.

- [ ] Playwright test STAFF chọn JD/ứng viên/đợt rồi ghép; lỗi giữ lựa chọn, disable nút khi pending; đổi JD xóa ứng viên cũ; đổi trang không giữ selection sai; thành công invalidate demands/candidates/placements. Hủy giải thích còn thuộc IOC và cập nhật số chờ. HR hiển thị đúng trường, null điểm và trạng thái tiến độ. Form JD chỉ gửi metadata hợp lệ cho INTERNSHIP và clear khi chuyển loại.
- [ ] Chạy `npm run test:e2e --prefix web -- tt02-internship-placements.spec.ts --workers=1`, xác nhận màn/API integration còn thiếu.
- [ ] Triển khai theo tokens/component sẵn có, không dependency mới. Phân biệt loading/error/empty ở mỗi query, render điểm hai chữ số; React Query key có jobId/page/company scope; không gọi mock trực tiếp từ browser. Giữ màn HR hiện tại nhưng thay nguồn HIRED bằng placement.
- [ ] Chạy Playwright mới, `npm run type-check --prefix web`, ESLint các file đổi và `npm run build --prefix web`; chụp/kiểm tra 360/768/1440px, nội dung dài, bàn phím, lỗi và danh sách rỗng.
- [ ] Commit `feat(TT-02): add staff placement and company intern screens`.

## Task 7: Seed, nghiệm thu tích hợp và PR

**Files:** cập nhật dev seed các service liên quan theo pattern hiện có; tạo `docs/api/TT-02-internship-placements.md`, `docs/api/TT-02-internship-placements.http`, `web/e2e/tt02-internship-placements-live.spec.ts`; cập nhật `docs/api/tt02-openapi.yaml`, `docs/architecture/service-conventions.md`, README/config mẫu nếu thêm biến; lưu ảnh trong `docs/design/tt02-internship-placements/`.

- [ ] Seed idempotent dev/test: hai công ty/HR, JD approved internship, candidate HIRED chưa ghép, chưa HIRED, placement hủy và active, đợt TT-02 riêng; không sửa kết quả TT-01. Ghi ID và tài khoản thật của seed trong hướng dẫn, không đoán UUID.
- [ ] Chạy stack thật với PostgreSQL + mock. Kiểm tra qua gateway: chưa HIRED=>409 và không gọi PM; thành công=>201 đúng LMS ID/batch; tắt mock=>503, SQL placement không đổi; hr1 chỉ A; hủy giữ member PM, ghép lại thành công. Bật mock lại sau test. Test tiến độ qua snapshot TT-01 thật, không chỉ frontend route stubs.
- [ ] Chạy mock tests, Maven company/profile/recruitment và module phụ thuộc, TT-01/TT-02 e2e liên quan, type-check/build, migration PostgreSQL, OpenAPI lint bằng công cụ repo hiện có. Ghi kết quả/lỗi môi trường đúng thực tế; không ghi pass cho test skip.
- [ ] Chụp ảnh STAFF và HR bằng dữ liệu demo, kiểm tra ảnh rồi thêm link vào tài liệu. Đảm bảo docs có lệnh chạy, cấu hình, migration, seed/reset, cách tắt mock/thử lại, quy tắc ALREADY_MEMBER và hủy không rút IOC.
- [ ] Review diff toàn nhánh so spec, kiểm tra scope/security/concurrency; sửa lỗi và chạy lại checks bị ảnh hưởng. `git diff --check` sạch; commit `docs(TT-02): document setup and acceptance evidence`.
- [ ] Push feature branch, tạo PR draft base `test`, tiêu đề `[TT-02] Ghép thực tập sinh vào đợt IOC`; mô tả thay đổi/cách chạy/dữ liệu mẫu/ảnh/OpenAPI/kết quả kiểm tra/rủi ro PM-DB không transaction chung. Không merge tự động.

## Tự rà soát kế hoạch

- DB/metadata: Task 2/4; mock và danh mục đợt: Task 1; điểm tạm: Task 3; API/role/company ownership: Task 4/5; UI: Task 6; seed/OpenAPI/ảnh/PR: Task 7.
- Năm Review Focus đều có ca kiểm tra ở task được chỉ định. Không cần service mới hoặc thư viện mới.
- Đường dẫn migration là phiên bản tiếp theo ở thời điểm lập kế hoạch; nếu đồng bộ base làm trùng version, tăng version mới, không sửa migration đã chạy.
