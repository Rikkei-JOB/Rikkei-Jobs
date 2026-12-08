# JD Applications and Interview Pass/Fail Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** HR quản lý hồ sơ theo từng JD và đánh giá từng vòng chỉ bằng Đạt / Không đạt.

**Architecture:** Tái sử dụng danh sách JD của company-service và danh sách đơn có jobId của recruitment-service. Thêm trang danh sách JD và trang ứng viên theo JD; giữ route chi tiết cũ. Loại score khỏi nghiệp vụ cập nhật và giao diện, giữ dữ liệu lịch sử.

**Tech Stack:** Next.js 16, React 19, TypeScript, React Query, Playwright; Java 21, Spring Boot 3, Maven, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-03-jd-applications-pass-fail-design.md` (thiết kế đã duyệt; các quyết định kỹ thuật được ghi riêng).

## Global Constraints

- Không thêm thư viện; đọc web/AGENTS.md, DESIGN.md và hướng dẫn Next.js cục bộ trước khi sửa UI.
- Mỗi vòng chỉ nhập Đạt / Không đạt; Chờ kết quả dành cho vòng chưa đánh giá.
- Không tự chuyển trạng thái đơn từ kết quả vòng.
- Điểm cũ lưu nguyên trong dữ liệu nhưng không dùng tiếp.
- Bao gồm JD đã đóng và JD chưa có ứng viên; có bộ lọc trạng thái JD.
- Quay lại phải giữ JD, bộ lọc và trang đang xem.
- Không xoá cột score hoặc chạy migration phá dữ liệu.

## Review Focus

- Đơn WITHDRAWN và đơn ứng tuyển lại: tổng trên JD phải khớp tổng đơn không lọc (Task 1).
- Truy cập JD công ty khác hoặc ID sai: không lộ thông tin, không giả thành JD rỗng (Task 2).
- Chuyển JD trong khi request cũ còn chạy: không hiện ứng viên JD trước (Task 2).
- Timeout lúc lưu vòng có score cũ: đối soát bằng result/note, không mất bản nháp hay ghi đè score (Task 3).
- Liên kết cũ và returnTo độc hại: chuyển đúng JD, không tạo điều hướng ngoài ứng dụng (Task 2).

## Bản đồ tệp

Các đường dẫn Java bên dưới viết tương đối với `server/services/<service>/src/main/java/com/rikkei/jobs/<domain>/`; test tương ứng trong `src/test/java/com/rikkei/jobs/<domain>/`. Các tên service/domain luôn là company-service/company hoặc recruitment-service/recruitment.

### Task 1: Tổng đơn theo JD, giữ tương thích thống kê hiện có

**Files:**
- recruitment-service: `controller/InternalApplicationController.java`.
- company-service: `client/ApplicationStatsClient.java`, `client/HttpApplicationStatsClient.java`, `dto/response/JobApplicationStatsResponse.java`, `service/impl/CandidateSourcingServiceImpl.java`.
- `web/src/interface/sourcing.ts`.
- Tests: recruitment-service `InternalApplicationStatsApiTest.java`; company-service `JobApplicationStatsApiTest.java` và test HTTP stats client hiện có.

**Interfaces:**
- Consumes: GET `/companies/me/jobs/application-stats`, GET `/internal/applications/stats?jobIds=...`.
- Produces: thêm `long totalApplications` ở mỗi JobStats/Item và `totalApplications: number` trong JobApplicationStatsItem. counts/invitedCount/appliedFromInviteCount giữ nguyên nghĩa.

- [x] Thêm test `totalApplicationsIncludesWithdrawnAndReapplications`: một JD có 1 SUBMITTED, 1 WITHDRAWN, 1 REJECTED của cùng người qua các lần nộp; assert totalApplications=3, counts.SUBMITTED=1, counts.REJECTED=1 và counts không thêm WITHDRAWN. JD không có đơn assert 0; JD công ty khác không xuất hiện.
- [x] Chạy test để xác nhận đỏ: từ server chạy `mvn -pl services/recruitment-service,services/company-service -am test -Dtest=InternalApplicationStatsApiTest,JobApplicationStatsApiTest -Dsurefire.failIfNoSpecifiedTests=false`.
- [x] Tính tổng bằng truy vấn group by job_id cho tất cả trạng thái, giới hạn jobIds được yêu cầu; truyền trường mới xuyên client tới response công ty. Không phát một request cho mỗi JD. Cập nhật fixture/constructor liên quan và tài liệu API thống kê.
- [x] Chạy lại lệnh trên: tất cả test mục tiêu PASS; thêm test giải mã HTTP cho trường mới và bảo toàn lỗi upstream 503.
- [x] Commit riêng các tệp task: `feat: expose complete application totals per job`.

### Task 2: Trang JD và trang ứng viên theo JD

**Files:**
- Modify `web/src/app/(pages)/(app)/hr/recruitment/page.tsx`.
- Create `web/src/app/(pages)/(app)/hr/recruitment/jobs/[jobId]/page.tsx`.
- Create `web/src/app/components/recruitment/hr-recruitment-job-list.tsx`.
- Modify `web/src/app/components/recruitment/hr-application-list.tsx`, `application-navigation.ts`, `hr-application-detail-view.tsx` trong cùng thư mục.
- Reuse `web/src/services/job.service.ts`, `sourcing.service.ts`, `hr-application.service.ts`, `web/src/hooks/use-job-application-stats.ts`.
- Create `web/e2e/hr-recruitment-by-jd.spec.ts`; cập nhật fixture/route kỳ vọng trong các test HR bị ảnh hưởng.

**Interfaces:**
- `HrRecruitmentJobList(): React.JSX.Element | null`: listMine({status,page,size:20}) và applicationStats(); ghép bằng jobId, hiển thị totalApplications.
- `HrApplicationList({jobId}: {jobId:string}): React.JSX.Element | null`: luôn gọi listHr({jobId,status,page,size:20}), không lấy jobId từ query để ghi đè prop.
- `/hr/recruitment?status=<JobStatus>&page=N` là danh sách JD.
- `/hr/recruitment/jobs/<uuid>?status=<ApplicationStatus>&page=N` là danh sách đơn; `jdStatus`/`jdPage` giữ ngữ cảnh danh sách JD nếu có.
- `hrListReturnUrl(value:string|null): string`: chấp nhận root hoặc jobs/UUID, dựng lại tham số whitelist theo loại route; từ chối external URL, hash, path lạ.

- [x] Viết test Playwright có JD A/B/CLOSED/0 hồ sơ: root chỉ hiện JD; bấm A chỉ hiện đơn A; lọc trạng thái và phân trang; mở hồ sơ rồi quay lại giữ URL và kết quả lọc; quay về JD giữ bộ lọc JD.
- [x] Thêm test 404/403 cho jobId không hợp lệ/ngoài công ty, tải lỗi thống kê hiển thị chưa tải được thay vì 0, request A trễ sau khi chuyển B không thay kết quả B; returnTo ngoài ứng dụng bị loại. Test URL cũ `/hr/recruitment?jobId=<uuid>&status=INTERVIEW&page=2` dẫn sang danh sách JD tương ứng và giữ lọc đơn.
- [x] Từ web chạy `npx playwright test e2e/hr-recruitment-by-jd.spec.ts`: xác nhận FAIL vì root chưa liệt kê JD.
- [x] Tạo hai màn bằng component/tokens hiện có. Trang con tải thông tin JD để phân biệt JD không tồn tại với JD 0 hồ sơ; kiểm tra quyền công ty theo API hiện có. Có loading/error/retry/empty và bộ lọc trạng thái đúng loại ở mỗi tầng; cache theo người dùng, token, jobId và bộ lọc. Giữ route chi tiết cũ, cập nhật returnTo whitelist và link cũ. Không đổi danh sách staff.
- [x] Chạy test mới và test HR navigation hiện có; PASS. Kiểm tra desktop/tablet/mobile theo DESIGN.md, bàn phím và tiêu đề JD dài.
- [x] Commit riêng task: `feat: organize HR applications by job`.

### Task 3: Bỏ điểm phỏng vấn xuyên backend, HR và mentor

**Files:**
- recruitment-service: `dto/request/UpdateRoundRequest.java`, `service/InterviewRoundService.java`; giữ score trong entity và DTO đọc cũ để tương thích.
- `web/src/services/hr-application.service.ts`, `web/src/hooks/use-mentor-rounds.ts`.
- `web/src/app/components/recruitment/interview-round-card.tsx`.
- `web/src/app/components/mentor/mentor-parts.tsx`, `mentor-profile.tsx`, `mentor-utils.ts`, `mentor.css` và nơi tiêu thụ điểm phỏng vấn được tìm bằng rg.
- Tests: recruitment-service `InterviewRoundServiceTest.java`, `InterviewRoundConcurrencyTest.java`, `InterviewLifecycleTest.java`; `web/e2e/interview-round-summary.spec.ts` và test mentor liên quan.
- Docs: `docs/api/UT-02-application-pipeline.md`.

**Interfaces:**
- `UpdateRoundRequest(@NotNull InterviewRoundResult result, @Size(max=2000) String note)`; result vẫn hỗ trợ PENDING/PASS/FAIL.
- `updateRound(id,roundId,payload:{result:RoundResult;note:string|null})` và `updateMentorRound(roundId,payload:{result:RoundResult;note:string|null})` giữ return type hiện có.
- `InterviewRound.score` và oldScore/newScore trong DTO đọc chỉ còn tương thích lịch sử; không dùng để render, tính trung bình, xác định dirty hoặc đối soát lưu.

- [x] Viết backend test `resultUpdatePreservesLegacyScore`: vòng score=85, cập nhật FAIL/note; assert score vẫn 85, result FAIL, revision giữ oldScore=newScore=85, trạng thái đơn vẫn INTERVIEW. Vòng mới score null cập nhật PASS vẫn null. Kiểm tra mentor được mời và HR có quyền như trước.
- [x] Cập nhật test UI: không có input điểm hoặc nhãn /100 ở HR và mentor kể cả fixture score=85; ghi chú giữ nguyên; chọn PASS/FAIL gửi đúng `{result,note}`; vòng PENDING vẫn Chờ kết quả; lưu lỗi giữ nháp. Thêm timeout rồi đọc lại vòng có score cũ để đối soát thành công theo result/note.
- [x] Từ server chạy `mvn -pl services/recruitment-service -am test -Dtest=InterviewRoundServiceTest,InterviewRoundConcurrencyTest,InterviewLifecycleTest -Dsurefire.failIfNoSpecifiedTests=false`; từ web chạy `npx playwright test e2e/interview-round-summary.spec.ts`. Xác nhận test mới đỏ trước khi sửa.
- [x] Bỏ score khỏi request và mọi writer; saveResult giữ nguyên round.score, revision chép score cũ sang cả hai phía. Bỏ form điểm, hiển thị điểm, phân hạng và trung bình điểm của mentor; xoá helper/CSS hết dùng. Giữ lịch sử result/note; không xoá dữ liệu score lịch sử. Tìm các consumer còn lại bằng rg, không sửa MatchScore hoặc điểm kỹ năng.
- [x] Chạy lại test mục tiêu và test mentor đã tìm được: PASS; kiểm tra tính hợp lệ, quyền và khóa đồng thời không thay đổi; cập nhật tài liệu API cho payload mới.
- [x] Commit riêng task: `feat: use pass fail results for interview rounds`.

### Task 4: Xác minh tích hợp và hoàn tất tài liệu

**Files:** các fixture e2e bị ảnh hưởng trong `web/e2e/`, tài liệu API liên quan, ảnh kiểm tra trong `docs/design/` theo quy chuẩn repo.

**Interfaces:** dùng nguyên giao diện của Task 1–3; không thêm endpoint hay thay đổi nghiệp vụ ở task này.

- [x] Tìm tất cả tham chiếu `/hr/recruitment`, payload score và kỳ vọng nhãn điểm phỏng vấn; cập nhật các test/fixture thực sự bị ảnh hưởng, giữ test staff và matching đúng nghĩa cũ.
- [x] Từ web chạy `npm run type-check`, `npm run lint`, `npm run build` và nhóm Playwright HR/mentor/interview liên quan. Chạy toàn bộ test hai service: từ server `mvn -pl services/recruitment-service,services/company-service -am test`. Ghi rõ nếu Docker/hạ tầng thiếu làm test chưa thể chạy; không ghi PASS khi chưa có bằng chứng.
- [x] Chụp và xem màn root JD, JD rỗng/có hồ sơ, hồ sơ chi tiết và form đánh giá ở desktop/tablet/mobile; xác nhận không tràn ngang, thao tác bàn phím được, có trạng thái tải/lỗi/rỗng.
- [x] Đọc diff kiểm tra không có migration xoá score, không tự chuyển trạng thái đơn, không đổi điểm khớp JD; cập nhật tài liệu và commit phần còn lại theo phạm vi.

## Tự rà soát kế hoạch

Đã đối chiếu phạm vi với thiết kế: JD đóng/rỗng, bộ lọc và quay lại thuộc Task 2; số đơn gồm WITHDRAWN thuộc Task 1; result/note, dữ liệu cũ, mentor và không tự chuyển trạng thái thuộc Task 3. Năm rủi ro Review Focus đều có test được chỉ định. Chưa triển khai sản phẩm hoặc chạy test; các lệnh trên dành cho giai đoạn thực thi.


## Kết quả thực thi — 04/12/2026

- Task 1–4 hoàn tất trên nhánh `codex/jd-applications-pass-fail` trong managed worktree.
- Backend: toàn bộ company-service, recruitment-service và module phụ thuộc chạy thành công; 417 + 289 + 14 = 720 test, không lỗi. Hai test HTTP stats bổ sung được chạy riêng sau lượt full backend.
- E2E toàn dự án: 283 passed, 20 skipped theo cấu hình. Sau chỉnh nhãn mentor, chạy lại role-alignment: 2 passed.
- Production build và TypeScript thành công. ESLint: 0 lỗi; 1 cảnh báo có sẵn tại web/commitlint.config.mjs.
- Đã kiểm tra ảnh desktop/tablet/mobile và form không có điểm; ảnh tại docs/design/jd-applications và docs/screenshots/UT-02/ut02-{hr-detail,mentor-reviews}.png.
- Reviewer độc lập tìm thấy cache JD không làm mới sau sửa tin; đã sửa bằng hierarchy jobKeys và refetch khi quay lại, kiểm thử tái hiện RED rồi GREEN.
- Quyết định thực thi: cài dependency mock trong workspace mới để chạy InterviewLiveFlowTest. Không thay dependency của dự án. Lượt E2E dùng chung server bị dừng theo vòng đời lượt khác được bỏ khỏi kết quả; kết quả cuối lấy từ lượt chạy độc lập.
- Điều chỉnh kiểm thử: fixture đi qua JD thay vì danh sách đơn toàn cục; bỏ thao tác ô điểm; test guest dùng base URL thực tế thay vì cổng 3101 cố định.
- Không còn phát hiện cần sửa từ review. Chưa merge hoặc push.
