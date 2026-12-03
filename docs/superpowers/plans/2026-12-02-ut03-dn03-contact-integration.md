# UT-03 DN-03 Contact Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** HR xin mở và xem liên hệ ngay trong DN-03, với quyền theo công ty và nhật ký cho mọi lần trả liên hệ thành công.

**Architecture:** Tái sử dụng UT-03 trong recruitment-service và CandidateContactPanel; DN-03 chỉ mở dialog có userId/jobId. Search/shortlist và cache NT-16 không chứa liên hệ. Backend quyết định quyền và commit audit trước khi trả dữ liệu.

**Tech Stack:** Java 21/Spring Boot, PostgreSQL/Flyway, Next.js/React/TypeScript, Base UI, Playwright/JUnit hiện có; không thêm thư viện.

**Spec:** `docs/superpowers/specs/2026-12-02-ut03-dn03-contact-integration-design.md` (đã duyệt).

## Global Constraints

- Email liên hệ là email đăng nhập; phone lấy từ profile hiện tại mỗi lần xem.
- Quyền toàn công ty, APPROVED không hết hạn; WITHDRAWN/REJECTED không mất quyền, hồ sơ riêng tư không thu hồi quyền đã có. Có cả hai căn cứ ưu tiên APPLICATION.
- Chỉ GET contact trả liên hệ và tạo log; các response HR khác null hoặc không có email/phone. Không đưa liên hệ vào cache NT-16, localStorage hoặc persisted store.
- Giữ hai bảng và migration hiện có; không sửa V9. Không sửa dữ liệu local thật làm fixture.
- Theo DESIGN.md và web/AGENTS.md; đọc tài liệu Next.js cài trong node_modules trước khi sửa UI.
- PR vào test, tiêu đề `[UT-03] Tích hợp bảo vệ liên hệ vào tìm ứng viên`; không tự merge.

## Review Focus

1. Response contact trễ sau khi đổi ứng viên hoặc token/công ty không được điền vào dialog mới (Task 2).
2. Đổi bộ lọc, trang hoặc tab trong lúc tải không giữ contact của ngữ cảnh cũ (Task 2).
3. Escape trong dialog xin mở chỉ đóng lớp trên và trả focus đúng (Task 2).
4. Mạng lỗi sau khi server ghi log không gây tự retry contact; người dùng được chủ động xem lại (Task 2).
5. Search/shortlist cache hit vẫn không lộ contact sau khi công ty được cấp quyền (Task 1).

## File map

- `web/src/app/components/sourcing/candidate-card.tsx`: thêm prop onContact và nút Liên hệ + nhãn đã ẩn.
- `web/src/app/components/contact/sourcing-contact-dialog.tsx` (mới): dialog tên ứng viên/JD, mount panel khi mở, hủy state khi đóng.
- `web/src/app/(pages)/(app)/hr/jobs/[id]/candidates/page.tsx`: sở hữu lựa chọn liên hệ, gắn cả Gợi ý/Quan tâm, reset theo ngữ cảnh tìm kiếm.
- `web/src/app/components/contact/candidate-contact-panel.tsx`: chỉ sửa nếu cần để bảo đảm lifecycle chung; giữ props userId/jobId.
- `web/e2e/ut03-sourcing-contact.spec.ts` (mới): fixture kết hợp DN-03/UT-03 và test integration UI.
- `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/CandidateContactApiTest.java`: kiểm tra liên hệ hiện tại và log.
- `server/services/company-service/src/test/java/com/rikkei/jobs/company/JobCandidateSearchApiTest.java`, `ShortlistApiTest.java`: kiểm response và cache không lộ liên hệ.
- `docs/api/UT-03-contact-privacy.md`, `docs/api/UT-03-verification.md`: cập nhật cách thao tác từ DN-03 và bằng chứng.

## Task 1: Bảo đảm contract quyền, dữ liệu mới và privacy

**Interfaces:** Giữ `ContactAccessService.canSeeContact(UUID companyId, UUID userId)`, `accessVia(...)`, `CandidateContactService.reveal(AuthPrincipal actor, UUID userId, String bearer)` và GET contact-access/contact hiện có. Không thêm trường liên hệ vào CandidateCard.

- [x] Đọc ContactAccessService, CandidateContactService, ContactResponsePrivacyTest, ContactLiveFlowTest, ContactCommitFailureTest, ContactPrivacyPersistenceTest và các DTO HR được spec liệt kê. Lập bảng endpoint/DTO/test bao phủ trong verification doc; xác minh migration V9 đã đủ bảng, unique PENDING và index.
- [x] Thêm `revealsCurrentLoginEmailAndProfilePhoneOnEveryRead` vào CandidateContactApiTest: lần 1 trả email/phone cũ; thay kết quả upstream test cho cùng user; lần 2 trả giá trị mới; count log tăng 2, cùng company/user và không lưu email/phone. Dùng test HTTP boundary hiện có để xác minh client lấy dữ liệu mới thay vì chỉ mock service.
- [x] Bổ sung kiểm tra còn thiếu cho REJECTED, HR khác cùng công ty, hồ sơ PRIVATE sau cấp quyền, hai căn cứ ưu tiên APPLICATION; tái sử dụng test sẵn có thay vì lặp lại.
- [x] Thêm assertion response search/shortlist (kể cả cache hit và công ty đủ quyền) không có email/phone thật; kiểm cache payload NT-16 không chứa chúng. Không chỉ kiểm DTO tĩnh.
- [x] Chạy test trước khi sửa; nếu contract đã đúng ghi nhận pass. Nếu phát hiện lỗi, giữ bài tái hiện đỏ rồi sửa tối thiểu mapping/client/cache ở service sở hữu, không thêm lớp policy thứ hai.
- [x] Chạy `mvn -f server/pom.xml -pl services/recruitment-service,services/company-service,services/profile-service,api-gateway -am test` với PostgreSQL test theo support class repo. Kết quả cần 0 failure; fixture riêng, không dùng DB local đang chạy ứng dụng.
- [x] Commit test và sửa BE/DB nếu có: `test(UT-03): verify current contacts and sourcing privacy`.

## Task 2: Dialog liên hệ trong DN-03

**Interfaces:** Bổ sung `onContact: (trigger: HTMLButtonElement) => void` vào CandidateCardProps. Tạo `SourcingContactDialog({candidate: CandidateCard, jobId: string, jobTitle: string, onClose: () => void})`; parent chỉ render khi đang mở. Dùng `CandidateContactPanel({userId, jobId})` và `contactService.status/request/reveal` hiện có, không thêm endpoint.

- [x] Viết fixture và bài `opensContactFromSuggestedAndShortlistWithoutRevealing` trong ut03-sourcing-contact.spec.ts: mỗi tab mở đúng ứng viên, đúng JD; render danh sách 0 call status/contact; mở dialog chỉ 1 status, 0 contact, không gọi invite/shortlist mutation. Chạy test để thấy thiếu nút Liên hệ.
- [x] Sửa card, thêm dialog, gắn parent; title gồm tên ứng viên và ngữ cảnh JD, nút đóng, nhãn `Liên hệ: đã ẩn`; chỉ mount một panel khi mở. Không fetch quyền riêng cho từng thẻ.
- [x] Viết/chạy test locked -> request đúng jobId và reason trim -> PENDING -> kiểm tra trạng thái APPROVED -> bấm xem; request form không yêu cầu chọn JD lại. Kiểm REJECTED hiện lý do và gửi lại, 409 refresh metadata, status lỗi Thử lại, contact 403/503 không hiện dữ liệu.
- [x] Viết/chạy `explicitRevealRefreshesAndCountsEachRead`: trạng thái eligible không tự reveal; Xem liên hệ trả dữ liệu, Xem lại trả email/phone mới; double click trong một request chỉ gọi một lần; lỗi mạng không tự retry; dữ liệu không xuất hiện trong localStorage/query cache.
- [x] Viết/chạy test đóng/mở lại, đổi ứng viên/JD, chuyển Gợi ý/Quan tâm, thay bộ lọc/phân trang, đổi token/công ty trong lúc có request trễ. Email cũ không hiển thị, mở lại chỉ tải quyền; muốn đọc contact phải bấm lại. Parent reset lựa chọn theo context; unmount/key theo phiên, jobId và userId để chặn response cũ. Không sửa client dùng chung nếu lifecycle panel đã đủ.
- [x] Viết/chạy test bàn phím: mở bằng Enter; mở Xin mở liên hệ; Escape đóng dialog con; focus về Xin mở liên hệ; Escape đóng dialog ngoài; focus về nút Liên hệ đúng thẻ. Giữ nguyên focus lock và aria của Base UI.
- [x] Chạy `npm --prefix web run test:e2e -- e2e/ut03-sourcing-contact.spec.ts e2e/ut03-hr-contact.spec.ts e2e/ut03-contact-workflow.spec.ts e2e/dn03-hr-sourcing.spec.ts --workers=2`. Tất cả bài không cần backend thật phải pass.
- [x] Commit `feat(UT-03): open contact controls from candidate sourcing`.

## Task 3: Kiểm chứng xuyên suốt và bàn giao

**Interfaces:** Giữ màn STAFF requests/logs và `/candidate/contact-access-logs`; chỉ sửa nếu test phát hiện lỗi trong phạm vi spec. Không thay workflow DN-03 mời ứng tuyển hoặc shortlist.

- [x] Mở rộng fixture UI cho luồng từ trang DN-03 -> gửi yêu cầu -> STAFF approve/reject -> quay lại DN-03 -> xem hai lần -> ứng viên thấy hai log đúng công ty. Test UI fixture chứng minh tương tác; ContactLiveFlowTest/DB tests ở Task 1 chứng minh quyền và audit thực, ghi rõ khác biệt trong doc.
- [x] Bổ sung ảnh dialog locked/PENDING/eligible/revealed và request form tại 1440/768/390 vào test visual có sẵn hoặc file test mới; kiểm không tràn ngang, nút đóng/gửi nhìn thấy hoặc cuộn tới được, tên/lý do dài xuống dòng.
- [x] Chạy web type-check, lint, build và E2E DN-03/UT-03 bị ảnh hưởng. Nếu workflow CI chạy toàn bộ E2E, chạy toàn bộ một lần; chỉ chạy lại thêm khi còn lỗi hoặc thay đổi. Không commit ảnh ngoài phạm vi do test khác sinh lại.
- [x] Cập nhật docs UT-03 nêu điểm vào DN-03, email đăng nhập/phone hiện tại, quyền không hết hạn và log không lưu contact. Ghi lệnh/kết quả thực tế, bảng privacy endpoint và giới hạn nội dung CV/free text.
- [x] `git diff --check`; review diff theo spec: kiểm response HR, actor company từ phiên, cache NT-16, audit commit, lifecycle và dialog lồng. Sửa finding và chạy lại test tương ứng.
- [x] Commit `docs(UT-03): document sourcing contact verification`; push nhánh vào remote và mở PR vào test với tiêu đề đã chốt. Theo dõi CI đến kết quả, sửa nếu fail trong phạm vi; bàn giao PR và trạng thái, không merge.

## Thứ tự và điều kiện hoàn tất

Task 1 -> Task 2 -> Task 3. Không thêm migration/API nếu kiểm chứng hiện trạng đã đáp ứng contract. Hoàn tất khi privacy/audit tests và UI integration pass, ảnh kiểm chứng được kiểm tra, PR đúng base test và báo chính xác trạng thái CI.

PR bàn giao: https://github.com/Rikkei-JOB/Rikkei-Jobs/pull/59. Review Important đã sửa và test lại; CI theo dõi trên PR.
