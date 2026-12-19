# Offer Branch Selection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** HR chọn chi nhánh làm việc hợp lệ khi gửi mới hoặc gửi lại offer, với chi nhánh của JD được chọn sẵn khi đủ điều kiện.

**Architecture:** Company-service trả danh sách chi nhánh theo tỉnh của JD và ID mặc định dựa trên chi nhánh gắn trực tiếp. Recruitment-service dùng danh sách hiện tại để xác minh `branchId` lúc gửi và lưu địa điểm vào `workLocation`. Web chọn từ danh sách được xác định theo đơn ứng tuyển.

**Tech Stack:** Java 21, Spring Boot, PostgreSQL, Node.js 24, Next.js, TypeScript, Playwright.

**Spec:** [`2026-12-19-hr-interview-and-offer-selection-design.md`](../specs/2026-12-19-hr-interview-and-offer-selection-design.md), phần offer.

## Global Constraints

- Chỉ chọn một chi nhánh đang hoạt động của công ty trong các tỉnh của JD gắn với đơn ứng tuyển.
- Chọn sẵn chi nhánh gắn trực tiếp với JD nếu chi nhánh thỏa điều kiện. Khi JD chưa gắn chi nhánh hoặc chi nhánh mất điều kiện, HR tự chọn.
- Các API gửi mới và gửi lại kiểm tra `branchId` tại thời điểm gửi. Offer đã gửi và lịch sử hiển thị địa chỉ tại thời điểm gửi. Không cần migration cho `work_location`.
- Đọc `web/AGENTS.md`, `DESIGN.md` và tài liệu Next.js cục bộ trước khi sửa giao diện. Dùng JDK 21 và Node.js 24.
- Các đường dẫn Java `controller/...`, `service/...`, `client/...` dưới mỗi module tính từ `server/services/<module>/src/main/java/com/rikkei/jobs/<package>/`. Test Java tính từ package tương ứng dưới `src/test/java`.

## Review Focus

- JD chưa gắn chi nhánh và chỉ có một lựa chọn. Trả mặc định `null` để HR xác nhận lựa chọn (Tasks 1, 3).
- Chi nhánh JD nằm ngoài tỉnh, ngừng hoạt động hoặc thuộc công ty khác. Bỏ mặc định và vẫn trả các lựa chọn hợp lệ (Task 1).
- HR đổi JD/đơn đang xem trong lúc tải. Phản hồi của đơn cũ không thể đặt mặc định hoặc kích hoạt nút gửi ở đơn mới (Task 3).
- Chi nhánh mất điều kiện sau khi mở form. Backend từ chối giao dịch và form yêu cầu chọn lại sau khi tải danh sách (Tasks 2, 3).
- Tạo offer thành công nhưng mất phản hồi, hoặc offer đã thu hồi. Giữ kiểm tra kết quả gửi và lưu địa chỉ phiên bản mới theo lựa chọn hợp lệ hiện tại (Tasks 2, 3).

---

### Task 1 — Cung cấp lựa chọn chi nhánh cho offer

**Files**

- Company: `controller/InternalJobController.java`, `service/JobContextService.java`, `service/impl/JobContextServiceImpl.java`, tạo `dto/response/JobOfferBranchesResponse.java`.
- Tests: tạo `JobOfferBranchesApiTest.java`. Chạy hồi quy `InterviewBranchesApiTest.java`, `JobOfferLocationApiTest.java`. Cập nhật `docs/api/company-openapi.yaml` và `docs/api/offer-job-branch-location.http`.

**Interfaces**

- `GET /internal/jobs/{jobId}/offer-branches?companyId={companyId}`, dùng `X-Internal-Key` theo API nội bộ hiện có. JD khác công ty hoặc không tìm thấy trả 404.
- `JobContextService.offerBranches(UUID jobId, UUID companyId): JobOfferBranchesResponse` với `JobOfferBranchesResponse(UUID jobId, UUID companyId, UUID defaultBranchId, List<InterviewBranchItem> branches)`. `InterviewBranchItem` sẵn có gồm `(UUID id, String name, String address, String provinceCode, String city)`.

- [ ] **Viết kiểm chứng.** `returnsOnlyActiveCompanyBranchesInJobProvinces` dùng JD hai tỉnh, gồm chi nhánh hợp lệ ở cả hai tỉnh và loại chi nhánh khác công ty, khác tỉnh hoặc INACTIVE. `defaultsOnlyToExplicitEligibleJobBranch` kiểm tra `$.defaultBranchId` chỉ có khi `job.branchId` thuộc `$.branches`. JD chưa gắn chi nhánh dù chỉ còn một lựa chọn, JD gắn chi nhánh mất điều kiện và JD thiếu tỉnh đều trả mặc định `null`. JD thiếu tỉnh trả `branches: []`. Kiểm tra yêu cầu sai công ty trả 404 và thiếu khóa bị từ chối.
- [ ] **Chạy kiểm chứng trước khi sửa.** Từ `server/` chạy `mvn -pl services/company-service -am test '-Dtest=JobOfferBranchesApiTest,InterviewBranchesApiTest,JobOfferLocationApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'`. API mới chưa tồn tại nên kiểm chứng mới phải thất bại.
- [ ] **Triển khai API.** Dùng chung truy vấn tỉnh của JD và chi nhánh ACTIVE cùng công ty với `interviewBranches`, giữ sắp xếp theo thứ tự tỉnh và tên. Tính mặc định từ `job.getBranchId()` và kiểm tra có trong danh sách. Giữ các API nội bộ đang có cho các caller hiện hữu.
- [ ] **Chạy lại lệnh test.** Các test đã chọn phải qua.
- [ ] **Commit riêng các file của task.** Dùng `feat(UT-07): expose eligible offer branches by job`.

### Task 2 — Xác minh chi nhánh và lưu địa điểm khi gửi offer

**Files**

- Recruitment: `client/JobOfferLocationClient.java`, `client/HttpJobOfferLocationClient.java`, thay `dto/integration/JobOfferLocation.java` bằng `dto/integration/JobOfferBranches.java`, `dto/response/OfferLocationResponse.java`, `dto/request/CreateOfferRequest.java`, `service/OfferLocationService.java`, `service/OfferCommandService.java`, `service/OfferQueryService.java`, `controller/HrOfferController.java`.
- Tests: `OfferJobBranchApiTest.java`, `HttpJobOfferLocationClientTest.java`, `HrOfferApiTest.java`. Cập nhật fixture `new CreateOfferRequest(...)` và stub `JobOfferLocationClient` trong các test khác. Cập nhật `docs/api/ut07-openapi.yaml`, `docs/api/UT-07-offer-employment.md` và request mẫu offer.

**Interfaces**

- `JobOfferLocationClient.getBranches(UUID jobId, UUID companyId): JobOfferBranches` gọi endpoint Task 1. `JobOfferBranches(UUID jobId, UUID companyId, UUID defaultBranchId, List<Branch> branches)`, `Branch(UUID id, String name, String address, String provinceCode, String city)`.
- `GET /recruitment/applications/{id}/offer-location` trả `OfferLocationResponse(UUID defaultBranchId, List<Branch> branches, String blockedReason)`. `OfferLocationResponse.Branch(UUID id, String name, String address, String city)`. `blockedReason` có giá trị khi danh sách rỗng. Thông báo `JD chưa có chi nhánh đang hoạt động trong các tỉnh đã chọn.`
- `CreateOfferRequest` thay `String workLocation` bằng `@NotNull UUID branchId` ở cùng vị trí. Trường địa chỉ ngoài contract không được dùng làm dữ liệu offer. `OfferLocationService.options(UUID jobId, UUID companyId): OfferLocationResponse` và `resolve(UUID jobId, UUID companyId, UUID branchId): String`.

- [ ] **Viết kiểm chứng.** `persistsSelectedBranchAndIgnoresClientAddress` chọn chi nhánh Đà Nẵng khác mặc định, gửi kèm `workLocation: "FAKE"`, kỳ vọng địa điểm lưu là `Đà Nẵng — 456 Đường mới, Đà Nẵng`. `rejectsIneligibleBranchAtSendTimeWithoutMutation` tải danh sách hợp lệ, đổi nguồn để loại ID đã chọn, POST trả 409, số phiên bản offer và trạng thái đơn giữ nguyên. Kiểm tra thiếu `branchId` trả 400. Đơn khác công ty trả 404 trước khi gọi company-service. `resendStoresFreshLocationWithoutChangingHistory` kiểm tra địa điểm cũ còn nguyên sau khi chi nhánh đổi, gửi lại lưu lựa chọn mới. Kiểm tra dependency lỗi khi gửi và khi đọc lựa chọn. Đọc lịch sử vẫn hoạt động.
- [ ] **Chạy kiểm chứng trước khi sửa.** Từ `server/` chạy `mvn -pl services/recruitment-service -am test '-Dtest=OfferJobBranchApiTest,HttpJobOfferLocationClientTest,HrOfferApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'`. Các kiểm chứng mới phải thất bại do nguồn địa điểm và request contract cũ.
- [ ] **Triển khai lấy và xác minh lựa chọn.** Cả đọc và gửi lấy `jobId`, `companyId` từ đơn đã kiểm tra quyền. Kiểm tra phản hồi đúng JD/công ty, danh sách hợp lệ và mặc định nằm trong danh sách. Khi gửi, lấy danh sách mới trong luồng gửi hiện có và tìm đúng `branchId`. Nếu vắng trả 409 `Chi nhánh đã chọn không còn hợp lệ. Vui lòng chọn lại.`. Ghép `Tên chi nhánh — Địa chỉ, Thành phố`, giữ kiểm tra giới hạn 700 ký tự và lưu vào `workLocation` trước khi phát hành. Bảo toàn kiểm tra gửi lại, khóa đơn, history và thông báo.
- [ ] **Chạy lại lệnh test.** Các test đã chọn phải qua.
- [ ] **Commit riêng các file của task.** Dùng `feat(UT-07): validate selected offer locations`.

### Task 3 — Cho HR chọn chi nhánh trên form offer

**Files**

- Web: `web/src/app/components/recruitment/offer-panel.tsx`, `web/src/interface/offer.ts`, `web/src/services/hr-application.service.ts`.
- Tests: `web/e2e/offer-job-branch-location.spec.ts`, `web/e2e/ut04-offer-recovery.spec.ts`, `web/e2e/ut07-offer-flow.spec.ts`. Cập nhật fixture `/offer-location` ở `web/e2e/recruitment-validation.spec.ts`, `ut02-match-advisory.spec.ts` và `ut04-board.spec.ts`.

**Interfaces**

- `OfferLocation = { defaultBranchId: string | null; branches: { id: string; name: string; address: string; city: string }[]; blockedReason: string | null }`. `CreateOfferPayload` yêu cầu `branchId: string`. Giữ `Offer.workLocation` để đọc offer.
- `hrApplicationService.offerLocation(id, signal?)` đọc lựa chọn Task 2. `hrApplicationService.sendOffer(id, payload)` gửi `branchId` cùng dữ liệu offer hiện có.

- [ ] **Viết kiểm chứng giao diện.** `defaultsToAttachedEligibleBranchAndSendsSelectedId` kiểm tra nhãn **Chi nhánh làm việc**, mặc định đúng, đổi lựa chọn và POST đúng `branchId`. `requiresSelectionWhenJdHasNoValidDefault` kiểm tra một lựa chọn duy nhất vẫn để trống và nút gửi bị chặn. `reloadsAfterSelectionBecomesIneligible` kiểm tra 409 tải lại danh sách, bỏ lựa chọn cũ và không tự gửi lại. Kiểm tra danh sách rỗng, lỗi tải/thử lại, đổi đơn không giữ phản hồi cũ. Giữ test mất phản hồi khi gửi và kiểm tra lại trạng thái.
- [ ] **Chạy kiểm chứng trước khi sửa.** Từ `web/` chạy `npm run test:e2e -- e2e/offer-job-branch-location.spec.ts e2e/ut04-offer-recovery.spec.ts`. Các kiểm chứng mới phải thất bại do form hiện chỉ đọc.
- [ ] **Triển khai ô chọn.** Hiển thị từng mục bằng tên và địa chỉ. Khởi tạo lựa chọn từ `defaultBranchId` khi tải form của đơn hoặc phiên bản offer mới. Giữ cơ chế hủy request và kiểm tra khóa tải theo đơn. Chặn gửi khi đang tải, lỗi, không có lựa chọn hợp lệ hoặc chưa rõ kết quả lần gửi trước. Sau 409, làm mới đơn và danh sách, cho HR xác nhận lựa chọn lại nếu form vẫn đủ điều kiện gửi. Giữ các trường còn lại của form và lịch sử offer.
- [ ] **Chạy lại kiểm chứng.** Chạy nhóm fixture trên, `npm run test:e2e -- e2e/recruitment-validation.spec.ts e2e/ut02-match-advisory.spec.ts e2e/ut04-board.spec.ts`, `npm run type-check`, `npm run lint`, `npm run build`. Chạy `e2e/ut07-offer-flow.spec.ts` theo các điều kiện trong tài liệu UT-07. Các lệnh phải thành công.
- [ ] **Commit riêng các file của task.** Dùng `feat(UT-07): add the offer branch picker`.

## Kiểm chứng tích hợp

- Chạy `mvn -f server/pom.xml clean test`, dùng Docker cho Testcontainers. Chạy Playwright trên Chromium và chụp giao diện desktop/mobile với mặc định, danh sách rỗng và lỗi.
- Tích hợp Company-service trước, sau đó triển khai Recruitment-service cùng web để contract đọc/gửi offer đổi đồng bộ.
- Sau thay đổi mã nguồn, cập nhật graphify theo cùng đường dẫn đã xây graph trong từng module bị sửa. Rà soát diff và đính kèm ảnh cho PR khi mở PR.
