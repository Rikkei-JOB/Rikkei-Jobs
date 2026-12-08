# TT-02 Staff Workspace Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** STAFF chọn nhu cầu từ danh sách và ghép ứng viên trong khung bên cạnh, xem lịch sử bằng tên người/JD.

**Architecture:** Giữ placement write path, mở rộng demand search tại company-service trước phân trang và history read projection tại recruitment-service. Frontend dùng React Query và component chung; tách demand list, placement form, history để giữ file nhỏ.

**Tech Stack:** Spring Boot/JPA, Next.js/React Query, UI components hiện có, Playwright.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-08-tt02-staff-workspace-redesign.md).

## Global Constraints

- Giữ nhánh feature/TT-02-internship-placements, cập nhật PR #67 base test; không merge.
- Native execution theo phương thức đã chọn trong chat; người dùng đã duyệt thiết kế để triển khai.
- Desktop từ 1024px: hai cột 60/40; mobile/tablet xếp dọc. Tokens DESIGN.md và component có sẵn, không dependency mới.
- Giữ HIRED/APPROVED, một placement hoạt động/user, khóa đồng thời, PM 201/ALREADY_MEMBER và cancellation semantics hiện có.
- Không hiển thị UUID thay tên người; ảnh đặt docs/screenshots/TT-02. Không chạm .playwright-mcp/.

## Review Focus

- Tìm kiếm kết quả ngoài trang đầu, tên chứa %/_ và chữ hoa: Task 1.
- History nhiều placement cùng người/JD, tên đợt không còn trong catalog và nguồn lỗi: Task 2.
- Chuyển nhu cầu/từ khóa khi query cũ trả muộn, refresh làm mất lựa chọn: Task 3.
- Tab chưa mở không được gọi history; pending mutation không đổi ngữ cảnh: Task 3.
- Dialog hủy đúng người, focus trở lại nút hợp lệ và trang cuối rỗng quay lại được: Task 3/4.

## Task 1: Tìm nhu cầu trước phân trang

**Files:** company `controller/InternalInternshipJobController.java`; recruitment `client/{InternshipJobClient,HttpInternshipJobClient}.java`, `service/InternshipPlacementQueryService.java`, `controller/StaffInternshipDemandController.java`; test `InternshipJobMetadataTest.java`, `InternshipPlacementApiTest.java`; OpenAPI public/internal TT-02.

**Interfaces:** thêm q optional, trim, tối đa 200 ký tự cho GET staff/internal internship-demands; public client `demands(int page,int size,String q)` tới internal. Không q giữ kết quả cũ. ILIKE/LOWER contains tên JD hoặc tên doanh nghiệp; %, _ là ký tự literal; count/filter trước page. Giữ overload `demands(page,size)` nếu callers hiện tại cần để không đổi nghĩa.

- [x] Viết test JD khớp ngoài trang đầu, tên doanh nghiệp, case-insensitive, q rỗng, ký tự wildcard, q quá dài; quan sát RED.
- [x] Implement predicate JPA cùng subquery Company name; encode q bằng URI builder. Cập nhật DTO/client/contract và forwarding test.
- [x] Chạy targeted rồi toàn company/recruitment phù hợp; PASS. Commit feat(TT-02): search internship demands before pagination.

## Task 2: History có tên

**Files:** recruitment `service/InternshipPlacementQueryService.java`, `controller/StaffInternshipDemandController.java`; tạo `dto/InternshipPlacementHistoryItem.java`; sửa `InternshipPlacementApiTest.java`; OpenAPI TT-02.

**Interfaces:** GET staff/internship-placements giữ mọi field Placement phẳng, thêm fullName/jobTitle/companyName/batchName. Enrich trang hiện tại bằng identity.getBatch, jobs.lookup, PM catalog batch lookup. batchName fallback batchId nếu catalog thiếu/không khả dụng; danh tính lỗi trả lỗi, không giả tên rỗng. Caching không cần thiết.

- [x] Test history tên chính xác, filter status, batch lookup duplicate IDs, missing batch fallback và identity unavailable; RED.
- [x] Implement projection và mapping theo userId/jobId/batchId, không cross-schema. Giữ history order/pagination và role.
- [x] Chạy toàn recruitment suite; PASS. Commit feat(TT-02): enrich staff placement history.

## Task 3: Workspace STAFF hai cột

**Files:** `web/src/app/components/internship-placements/staff-internship-placements.tsx`; tạo `internship-demand-list.tsx`, `internship-placement-form.tsx`, `internship-placement-history.tsx`; sửa `web/src/interface/internship-placement.ts`, `web/src/services/internship-placement.service.ts`, `web/e2e/tt02-internship-placements.spec.ts`.

**Interfaces:** demand params thêm q; history item mở rộng placement thêm tên. Root giữ tab, query/search/page/selection và mutations; child nhận dữ liệu/query-state và callbacks typed. Trạng thái dùng tên nghiệp vụ, không expose server enums HIRED/PLACED trong copy người dùng khi có nhãn tiếng Việt.

- [x] Sửa Playwright chọn JD bằng radio; test search gọi server q/resetpage, summary, ghép liên tiếp giữ JD/đợt, active-only history tải sau chọn tab, lọc status và dialog hủy; RED.
- [x] Implement header gọn + Tabs, layout 60/40 lg, panel sticky desktop. Query keys có q/tab/status; history enabled khi mở tab, candidate enabled khi JD còn trong snapshot. Không auto chọn đợt mong muốn. Khi ghép pending khóa toàn bộ context; thành công message chứa tên người/đợt và invalidates đúng data, xóa người đã ghép.
- [x] Dùng Dialog hiện có cho hủy; hiển thị người/JD/đợt, mô tả giữ task/mentor/điểm, loading và lỗi đúng người. Chỉ phân trang khi cần, page>1 rỗng vẫn quay về được.
- [x] Chạy E2E TT02, typecheck và ESLint file đổi; PASS. Commit feat(TT-02): redesign staff placement workspace.

## Task 4: Kiểm chứng và PR

**Files:** docs/api/TT-02-internship-placements.md, docs/screenshots/TT-02/*, hai OpenAPI TT02 và spec hiện tại.

- [x] Chạy toàn company/recruitment + dependency tests, mock tests, TT01/TT02 e2e, typecheck/lint/build. Giữ bằng chứng skip có sẵn đúng thực tế. Kiểm tra YAML/ref.
- [x] Chụp và xem 360/768/1440, trạng thái empty/loading/error và tên dài. Kiểm tra layout keyboard và hủy focus. Không thay ảnh HR không liên quan.
- [x] Fresh whole-change review theo skill requesting-code-review; sửa Important/Critical bằng regression RED→GREEN, ghi rulings và minor deferrals.
- [x] Commit docs/ảnh, push, cập nhật PR #67 với screenshot links mới và kết quả kiểm tra. Không yêu cầu merge.

## Self-review

Mọi yêu cầu spec có task sở hữu: search=1, history names=2, layout/tab/selection/dialog=3, responsive/bằng chứng/PR=4. Không thay write APIs hay schema DB. Các endpoint cũ tiếp tục tương thích khi không truyền q; history chỉ thêm field.
