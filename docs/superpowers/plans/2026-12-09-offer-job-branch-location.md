# Offer Job Branch Location Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans or superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Địa điểm offer là trường chỉ đọc lấy từ chi nhánh của JD, được backend xác minh và lưu tại thời điểm gửi.

**Architecture:** Company-service cung cấp ngữ cảnh địa điểm qua API nội bộ riêng, không phụ thuộc tra email HR ở application-context. Recruitment-service cung cấp API đọc địa điểm theo đơn cho form và dùng cùng nguồn dữ liệu để xác minh lúc gửi. Giữ `offers.work_location` để lưu bản chụp văn bản; offer cũ không cần chuyển đổi.

**Tech Stack:** Java 21, Spring Boot, JPA, PostgreSQL, Next.js, React, TypeScript, Playwright.

**Spec:** `docs/superpowers/specs/2026-12-09-offer-job-branch-location-design.md` (đã được người dùng duyệt).

## Global Constraints

- Không cho HR nhập địa điểm hoặc chọn chi nhánh khác JD.
- Chặn gửi mới/gửi lại nếu JD thiếu chi nhánh hoặc chi nhánh ngừng hoạt động.
- Backend kiểm tra JD, công ty và chi nhánh khi gửi; không tin địa điểm từ trình duyệt.
- Offer đã gửi và lịch sử giữ địa điểm đã lưu; gửi lại lấy dữ liệu hiện tại.
- Giữ nguyên điều kiện phỏng vấn, lương, ngày bắt đầu, hạn trả lời và quyền truy cập.
- Không thêm thư viện, không sửa migration Flyway đã áp dụng.
- Đọc AGENTS.md áp dụng cho từng thư mục trước khi sửa; giữ riêng thay đổi Flyway có sẵn trong workspace.
- Trước khi thay đổi HTTP contract, dùng các skill Postman api-discovery/api-engineer liên quan để kiểm tra callers và lưu contract/checks theo workflow hiện có.

## Review Focus

- Địa chỉ dài: tên 255 + địa chỉ 255 + thành phố 100 vượt giới hạn work_location 500; tăng lên 700 bằng migration mới và cập nhật mapping, không cắt chuỗi.
- Trình duyệt cũ gửi workLocation tự nhập: bỏ qua giá trị đó và dùng dữ liệu máy chủ; không bắt buộc field này trong request mới.
- Timeout/null hoặc payload sai từ company-service: chặn gửi, không tạo offer/chuyển trạng thái; offer cũ vẫn xem được.
- Dữ liệu JD/chi nhánh đổi sau khi tải form: lấy lại dữ liệu lúc gửi, kiểm tra trạng thái hiện tại.
- Đơn khác công ty: từ chối trước khi gọi nguồn địa điểm; API nội bộ phải kiểm tra companyId của JD khớp yêu cầu.

---

### Task 1: Cung cấp địa điểm JD tại company-service

**Files:**
- Modify: `server/services/company-service/src/main/java/com/rikkei/jobs/company/controller/InternalJobController.java`
- Modify: `server/services/company-service/src/main/java/com/rikkei/jobs/company/service/JobContextService.java`
- Modify: `server/services/company-service/src/main/java/com/rikkei/jobs/company/service/impl/JobContextServiceImpl.java`
- Create: `server/services/company-service/src/main/java/com/rikkei/jobs/company/dto/response/JobOfferLocationResponse.java`
- Create test: `server/services/company-service/src/test/java/com/rikkei/jobs/company/JobOfferLocationApiTest.java`
- Update: `docs/api/company-openapi.yaml`

**Interfaces:**
- `GET /internal/jobs/{jobId}/offer-location?companyId={companyId}`, bảo vệ bằng X-Internal-Key như API nội bộ hiện có.
- `JobContextService.offerLocation(UUID jobId, UUID companyId)` trả `JobOfferLocationResponse(UUID jobId, UUID companyId, UUID branchId, String branchName, String address, String city, String branchStatus)`.
- JD không tồn tại/khác công ty hoặc chi nhánh khác công ty: 404. JD thiếu chi nhánh: trả các field branch null. Chi nhánh ngừng hoạt động: trả INACTIVE để bên gọi hiển thị lý do.

- [ ] Viết test cho ACTIVE, INACTIVE, thiếu branch, sai công ty, thiếu internal key. ACTIVE phải trả tên/địa chỉ hiện tại của branch, không dùng city/address đã chụp trên JD.
- [ ] Chạy `mvn -pl services/company-service -am test -Dtest=JobOfferLocationApiTest -Dsurefire.failIfNoSpecifiedTests=false` từ `server/`; xác nhận test mới thất bại vì endpoint chưa có.
- [ ] Bổ sung record, service method và controller; đọc JD/branch trong transaction readOnly, không gọi identity-service. Cập nhật contract và saved requests theo workflow API.
- [ ] Chạy lại test trên, kỳ vọng không lỗi. Kiểm tra contract bằng tooling repo hiện có.
- [ ] Commit riêng các file thuộc task với message `feat: expose job branch location for offers`.

### Task 2: Xác minh và lưu địa điểm offer tại recruitment-service

**Files:** (Java paths bên dưới tương đối với `server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment/`)
- Create: `client/JobOfferLocationClient.java`, `client/HttpJobOfferLocationClient.java`, `dto/integration/JobOfferLocation.java`
- Modify: `controller/HrOfferController.java`, `service/OfferQueryService.java`, `service/OfferCommandService.java`, `dto/request/CreateOfferRequest.java`, `entity/Offer.java`
- Create: `dto/response/OfferLocationResponse.java`
- Create migration: `server/services/recruitment-service/src/main/resources/db/migration/V16__offer_location_length.sql` (xác nhận V16 còn trống trước khi thực thi).
- Test: `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/HrOfferApiTest.java`
- Create test: `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/HttpJobOfferLocationClientTest.java`
- Update mock clients/fixtures hiện có của các test bị ảnh hưởng; cập nhật contract recruitment trong `docs/api/` theo đường dẫn tìm được khi thực thi.

**Interfaces:**
- `JobOfferLocationClient.getLocation(UUID jobId, UUID companyId): JobOfferLocation` gọi endpoint Task 1, dùng base URL, internal key, timeout và error mapping theo `HttpJobApplicationClient`/`RecruitmentHttpSupport`.
- `GET /hr/applications/{applicationId}/offer-location` theo prefix thực tế của HrOfferController: HR thuộc công ty của đơn; response `OfferLocationResponse(String workLocation, String blockedReason)`.
- Thiếu branch: workLocation null, blockedReason `JD chưa có chi nhánh. Vui lòng cập nhật chi nhánh cho JD trước khi gửi offer.`
- INACTIVE: blockedReason `Chi nhánh đã ngừng hoạt động. Vui lòng cập nhật chi nhánh cho JD trước khi gửi offer.` Có thể trả địa điểm để xem nhưng không cho gửi.
- Địa điểm hợp lệ định dạng `Tên chi nhánh — Địa chỉ, Thành phố` (strip từng phần); API lỗi dependency dùng cơ chế hiện có, không trả trạng thái hợp lệ giả.
- Giữ field `CreateOfferRequest.workLocation` tùy chọn để tương thích client cũ, bỏ validation bắt buộc; backend luôn bỏ qua giá trị client gửi.

- [ ] Thêm test gửi không có workLocation vẫn thành công với branch ACTIVE; gửi workLocation giả vẫn lưu địa điểm máy chủ. Test missing/inactive/khác công ty và dependency timeout/null/payload thiếu tên/địa chỉ: không lưu offer, không chuyển đơn sang OFFER.
- [ ] Thêm test GET location kiểm tra quyền; kiểm tra backend lấy lại dữ liệu khi gửi sau khi branch đổi; gửi lại sau thu hồi dùng branch hiện tại. Offer cũ vẫn đọc được khi company-service lỗi. Thêm test tên/địa chỉ dài hơn 500 ký tự lưu đầy đủ và test snapshot không đổi sau cập nhật branch.
- [ ] Chạy `mvn -pl services/recruitment-service -am test -Dtest=HrOfferApiTest,HttpJobOfferLocationClientTest -Dsurefire.failIfNoSpecifiedTests=false` từ `server/`; xác nhận test mới thất bại trước khi sửa.
- [ ] Implement client, DTO, GET location và kiểm tra lại trong send sau khi xác minh quyền/điều kiện nghiệp vụ. Xác minh response jobId/companyId đúng request, branch ACTIVE và dữ liệu không rỗng; dữ liệu sai từ upstream là lỗi dependency. Không sửa logic offer cũ hoặc tiêu chí eligibility.
- [ ] Tăng cột bằng `ALTER TABLE offers ALTER COLUMN work_location TYPE VARCHAR(700);`, sửa entity length=700. Không sửa migration V4. Chốt tính tương thích H2/PostgreSQL qua test migration hiện có.
- [ ] Chạy lại targeted tests; sau đó `mvn -pl services/company-service,services/recruitment-service -am test` từ `server/`. Cần PostgreSQL/Testcontainers hoạt động; ghi rõ test bị skip nếu có. Xác minh migration trên DB thử nghiệm trước khi áp dụng môi trường đang chạy.
- [ ] Commit file của task với message `feat: derive offer location from job branch`.

### Task 3: Form offer chỉ đọc và kiểm chứng toàn luồng

**Files:**
- Modify: `web/src/app/components/recruitment/offer-panel.tsx`
- Modify: `web/src/services/hr-application.service.ts`
- Modify: `web/src/interface/offer.ts`
- Modify: `web/e2e/ut07-offer-flow.spec.ts`, `web/e2e/ut04-offer-recovery.spec.ts`
- Create: `web/e2e/offer-job-branch-location.spec.ts`

**Interfaces:**
- `hrApplicationService.offerLocation(applicationId: string): Promise<{workLocation: string | null; blockedReason: string | null}>` dùng endpoint Task 2.
- `SendOfferRequest.workLocation` (tên type thực tế trong `interface/offer.ts`) thành tùy chọn hoặc bỏ khỏi payload frontend; response Offer.workLocation giữ nguyên.

- [ ] Thêm Playwright test form hiển thị địa điểm chỉ đọc, gửi không chứa địa điểm tự nhập; missing/inactive chặn nút gửi và hiện lý do; lỗi mạng có thử lại và không fallback nhập tay. Thêm case gửi lại, offer cũ vẫn hiển thị snapshot khi endpoint location lỗi.
- [ ] Chạy `npx playwright test e2e/offer-job-branch-location.spec.ts` từ `web/` theo setup E2E hiện có; xác nhận test mới thất bại.
- [ ] Tải location khi mở form có thể gửi mới/gửi lại, dùng pattern fetching hiện có; bỏ state nhập workLocation. Hiển thị trường có label và readOnly, loading/error/retry rõ ràng; chặn gửi trong loading/error/blocked. Không dùng dữ liệu application trước nếu đổi applicationId, hủy/bỏ qua response cũ. Không gọi endpoint này làm điều kiện đọc offer đã gửi.
- [ ] Khi POST báo branch không hợp lệ, hiển thị lý do và tải lại location; vẫn giữ cơ chế xử lý kết quả chưa rõ và chống gửi trùng hiện có.
- [ ] Chạy `npm run type-check`, `npx eslint src/app/components/recruitment/offer-panel.tsx src/services/hr-application.service.ts src/interface/offer.ts` và `npx playwright test e2e/offer-job-branch-location.spec.ts e2e/ut07-offer-flow.spec.ts e2e/ut04-offer-recovery.spec.ts` từ `web/`. Kỳ vọng exit 0, không test lỗi.
- [ ] Kiểm tra UI thực tế và API toàn luồng: ACTIVE gửi thành công; thiếu/ngừng hoạt động chặn; đổi branch sau gửi giữ snapshot; gửi lại dùng branch mới. Chạy checks contract/API đã lưu; báo rõ nguồn live/mock.
- [ ] Commit file task với message `feat: show offer job branch as read-only location`.

## Handoff

Người dùng đã duyệt và chọn tự triển khai trong chat, không dùng subagent. Đã triển khai các phần của Task 1–3; bằng chứng kiểm chứng cuối ghi tại phần kết quả bên dưới.

Maven chưa có trên PATH của máy tại thời điểm khảo sát; khi thực thi dùng Maven sẵn có hoặc container Maven Java 21 gắn checkout, không mặc định các lệnh đã chạy. Chỉ claim test/build thành công khi có output xác nhận.


## Kết quả thực thi 09/12/2026

- Hoàn tất Task 1–3, tự triển khai và tự review toàn bộ thay đổi, không dùng subagent theo yêu cầu.
- `mvn -f server/pom.xml -pl services/company-service,services/recruitment-service -am clean test`: PASS; common-core 14, company-service 478, recruitment-service 342; không lỗi hoặc skip.
- Type-check và ESLint các file thay đổi: PASS.
- Playwright 5 file offer/recovery/validation/board: 33 PASS; gồm viewport 1440, 768, 390; đã xem ảnh desktop/mobile và không có tràn ngang.
- Một lượt E2E gặp ERR_ABORTED khi chuyển trang; lượt cuối chạy workers=2 qua toàn bộ. Một lượt backend incremental thiếu metadata tên tham số; đã khai báo rõ path variable và clean rebuild qua toàn bộ.
- Docker build thành công; hai service healthy, readiness UP. DB local đã áp dụng V16 thành công, work_location dài 700. API nội bộ live trả đúng ngữ cảnh JD cũ chưa có chi nhánh. Các test tạo/gửi offer dùng DB Testcontainers và HTTP fixtures, không tạo offer trong DB local đang dùng.
- OpenAPI YAML parse thành công và có file HTTP request để chạy lại. CLI Postman cũ không hỗ trợ status; không có bằng chứng tra cứu Context Graph bên ngoài repo. Kiểm chứng API dựa trên repo, MockMvc, HTTP client test và endpoint nội bộ live.
- Thay đổi Flyway V11.1 của công việc trước là điều kiện để test/service khởi động; ghi riêng khỏi feature offer.
