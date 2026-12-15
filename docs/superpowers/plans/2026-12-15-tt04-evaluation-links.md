# TT-04 Evaluation Links Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal** — Mentor mở đúng phiếu thực tập từ lms-pm bằng một lần bấm và có thể mở lại phiếu đã gửi ở chế độ chỉ xem.

**Architecture** — Assessment sở hữu link, ánh xạ đợt và phiếu. Identity cấp phiên giới hạn với khóa ký riêng. FE chuyển tiếp `evaluationId` và giữ phiên đánh giá theo tab để DG-04 dùng lại API đọc, lưu và gửi của DG-01.

**Tech Stack** — Java 21, Spring Boot, PostgreSQL, Flyway, Next.js, Playwright.

**Spec** — [Thiết kế TT-04](../specs/2026-12-15-tt04-evaluation-links-design.md).

## Điều kiện chung

- Nhánh `feature/TT-04-evaluation-links` từ `test`. PR base `test`, tiêu đề bắt đầu `[TT-04]`.
- Link hết hạn sau 7 ngày. Phiên tối đa 60 phút và hết hiệu lực khi link tương ứng hết hạn hoặc bị thay thế. Token link có ít nhất 32 byte ngẫu nhiên, được mã hóa base64url và chỉ lưu hash SHA-256.
- Đường dẫn công khai qua gateway là `POST /api/v1/integrations/pm/evaluation-links` và `POST /api/v1/evaluate/redeem`. Cả hai trả `Cache-Control: no-store`. Endpoint Identity và Profile nội bộ nằm ngoài gateway và yêu cầu `X-Internal-Key`.
- Dùng endpoint PM và script mock hiện có. Chốt trước khi nối FE đường dẫn DG-04 nhận `evaluationId` và cách màn đó nhận client đánh giá. Dùng mẫu `INTERNSHIP` đang hoạt động được cấu hình theo UUID đợt.

## Trọng tâm review

- Hai lần cấp đồng thời chỉ để lại một link hiện hành, kể cả sau khi caller thử lại.
- Hai lần mở đồng thời hoặc một phiên DG-01 thường tạo cùng lúc chỉ có một phiếu thực tập cho bộ ba đã duyệt.
- Phiên từ link bị thay thế bị từ chối ngay tại Assessment, kể cả khi chữ ký và `exp` còn hợp lệ.
- Profile lỗi khi gửi thì vẫn là `DRAFT`. Thử gửi lại vẫn dùng quy trình ghi bằng chứng và bù trừ DG-01.
- Phiên tab đánh giá giữ được khi reload cùng tab và không ghi đè phiên đăng nhập chung. Tab mới mở bằng URL link gốc có thể đổi phiên mới.

## 1. Identity và phiên đánh giá

**Files** — `server/services/identity-service/src/main/java/com/rikkei/jobs/identity/controller/InternalEvaluationIdentityController.java`, `service/EvaluationIdentityService.java` trong cùng module, `server/libs/common-core/src/main/java/com/rikkei/jobs/common/config/security/jwt/EvaluationSessionJwt.java`, cấu hình hai service và `server/services/identity-service/src/test/java/com/rikkei/jobs/identity/InternalEvaluationIdentityApiTest.java`.

- [ ] Thêm API test `candidateLookupRequiresInternalKey`, `mentorBootstrapIsIdempotent`, `rejectsOtherRoleOrBlockedMentor`, `evaluationSessionIsRejectedByNormalJwtVerifier`. Kiểm cùng email chuẩn hóa có cùng UUID và phiên chỉ chứa `mentorId`, `evaluationId`, `linkId` cùng thông tin phát hành/hết hạn.
- [ ] Chạy `mvn -f server/pom.xml -pl services/identity-service -am test '-Dtest=InternalEvaluationIdentityApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'` và xác nhận các ca contract chưa đạt.
- [ ] Cài `POST /internal/evaluation-identities/candidate` với `{lmsUserId}` → `{userId}` và `POST /internal/evaluation-identities/mentor` với `{mentorEmail}` → `{mentorId}`. Chỉ trả ứng viên hợp lệ. Dùng ràng buộc email và xử lý tranh chấp tạo mentor bằng cách đọc lại và kiểm role, trạng thái.
- [ ] Cài `POST /internal/evaluation-identities/session` với `{mentorId,evaluationId,linkId,linkExpiresAt}` → `{accessToken,expiresAt}`. Identity kiểm lại mentor còn hợp lệ và dùng `EvaluationSessionJwt` với khóa riêng `EVALUATION_SESSION_SECRET`, TTL `min(60 phút, thời gian còn lại của link)`. Assessment xác thực bằng cùng khóa và audience riêng. Khóa JWT đăng nhập vẫn dùng để xác thực phiên đăng nhập thông thường.
- [ ] Chạy lại lệnh test và xác nhận tất cả ca mới pass. Commit phần Identity và lớp JWT cùng nhau.

## 2. Cấp link, đổi link và giới hạn truy cập Assessment

**Files** — Trong `server/services/assessment-service`, thêm migration `V7__evaluation_links.sql` hoặc số kế tiếp còn trống khi bắt đầu, `controller/EvaluationLinkController.java`, `service/EvaluationLinkService.java`, `client/EvaluationIdentityClient.java`, `client/PmEvaluationAssignmentClient.java`, `config/EvaluationSessionAuthenticationFilter.java` và `EvaluationLinkApiTest.java` dưới cây package tương ứng. Sửa `EvaluationServiceImpl`, `EvaluationRepository`, `AssessmentSecurityConfig` và gateway `application.yml`.

- [ ] Viết `issueRequiresServiceKey`, `rejectsUnassignedMentor`, `rejectsUnmappedBatch`, `storesOnlyHash`, `reissueRevokesPreviousLinkAndSession`, `concurrentRedemptionsReuseDraft`, `regularCreateAndLinkRedeemReuseSameInternshipDraft`, `scopedSessionCannotAccessOtherEvaluation`, `submittedEvaluationRemainsReadOnly`, `invalidOrExpiredTokenIsRejected`. Dùng PostgreSQL cho kiểm tra ràng buộc và tranh chấp đồng thời.
- [ ] Chạy `mvn -f server/pom.xml -pl services/assessment-service -am test '-Dtest=EvaluationLinkApiTest,EvaluationCreateApiTest,EvaluationSubmitApiTest' '-Dsurefire.failIfNoSpecifiedTests=false'` và xác nhận các ca mới chưa đạt.
- [ ] Thêm bảng `evaluation_links` và `revoked_at` để giữ dấu vết link bị thay thế. Áp dụng unique trên `token_hash`, một link chưa thu hồi theo `(mentor_email,user_id,batch_id)` và một phiếu `INTERNSHIP` có đợt theo `(user_id,batch_id,mentor_id)`. Kiểm dữ liệu hiện hữu trước migration. Báo rõ bộ ba bị trùng nếu có để xử lý dữ liệu, tránh gộp phiếu đã gửi tự động. Hai đường tạo phiếu cùng tuân thủ ràng buộc và đọc lại phiếu đã tạo khi gặp tranh chấp.
- [ ] `issue(IssueRequest) → IssueResponse(url)` kiểm `X-Service-Key` trước xử lý nghiệp vụ, xác minh PM bằng `GET /pm/students/{lmsUserId}/internships`, tra UUID ứng viên bằng Identity và dùng `internship_batch_links`. Thu hồi và cấp link trong một giao dịch. Dùng ràng buộc duy nhất và thử lại giao dịch khi hai request thay cùng link.
- [ ] `redeem(RedeemRequest) → RedeemResponse(evaluationId,status,accessToken,expiresAt)` nhận `{token}`, xác thực hash và hiệu lực, tra/tạo mentor, lấy phiếu hiện có hoặc tạo nháp với mẫu đang hoạt động tra theo UUID đợt. Bổ sung `template_id` nullable vào ánh xạ TT-03 bằng migration mới để các đợt hiện hữu vẫn đọc được. Chỉ ghi `used_at` lần đầu khi đã cấp được phiên, hết hạn dùng lỗi rõ ràng để FE hiển thị hướng dẫn liên hệ cán bộ.
- [ ] Bộ lọc Assessment chỉ nhận phiên đánh giá trên `GET /evaluations/{id}`, `PUT /evaluations/{id}` và `POST /evaluations/{id}/submit`. Kiểm chữ ký, audience, quyền trên đúng `id` và trạng thái link trước khi đưa principal `MENTOR` vào luồng DG-01. Luồng thông thường vẫn dùng JWT đăng nhập. Gateway chuyển hai đường dẫn công khai bằng `StripPrefix=2` như các route sẵn có.
- [ ] Chạy lại test Assessment và kiểm tra qua gateway. Commit migration, API và kiểm thử cùng nhau.

## 3. Gửi phiếu từ phiên giới hạn và ghi bằng chứng

**Files** — `EvaluationServiceImpl.java`, `HttpProfileEvidenceClient.java`, `EvaluationSubmitApiTest.java` trong Assessment. Trong Profile dùng `InternalMentorEvidenceController.java`, `ProfileSecurityConfig.java` và thêm API test cho đường gọi nội bộ mới.

- [ ] Thêm ca gửi từ phiên đánh giá, ca Profile trả lỗi rồi gửi lại, ca Profile từ chối thiếu/sai key và ca rollback phải gọi bù trừ bằng cùng cơ chế xác thực. Dùng module test Assessment và Profile để thấy các ca mới chưa đạt.
- [ ] Thêm `POST /internal/profiles/{userId}/assessment-mentor-skills` yêu cầu key nội bộ và chỉ gọi logic nhập bằng chứng sẵn có. `HttpProfileEvidenceClient` dùng route nội bộ này khi Assessment đã xác thực phiên đánh giá và giới hạn phiếu. Giữ đường gọi hiện tại của phiên đăng nhập thông thường để giữ quy tắc xác thực của bên gọi cũ.
- [ ] Chạy `mvn -f server/pom.xml -pl services/assessment-service,services/profile-service -am test`. Xác nhận vẫn thực hiện rollback và bù trừ theo DG-01. Commit phần ghi bằng chứng.

## 4. FE, dữ liệu demo và PR

**Files** — `web/src/app/(pages)/(home)/evaluate/[token]/page.tsx`, `web/src/services/evaluation-link.service.ts`, màn DG-04 nhận `evaluationId`, `web/e2e/tt04-evaluation-links.spec.ts`, `scripts/tt04/seed.ps1`, `docs/api/tt04-openapi.yaml`, `docs/api/TT-04-evaluation-links.md`.

- [ ] Viết ca Playwright `opensCorrectEvaluationAcrossTwoBatches`, `showsInvalidAndExpiredLinkErrors`, `reopensSubmittedEvaluationReadOnlyInFreshContext`, `reloadKeepsEvaluationSessionAndPreservesExistingLogin`. Chạy `npm run test:e2e -- e2e/tt04-evaluation-links.spec.ts` trong `web/` để xác nhận luồng chưa có.
- [ ] Trang nhận link chờ auth store hydrate, rồi gửi yêu cầu đổi link. Phiên đánh giá lưu theo tab (`sessionStorage`) với `evaluationId` và `expiresAt`, tách khỏi phiên đăng nhập. Với phiên đăng nhập hiện có, Assessment đối chiếu UUID người đăng nhập với mentor trước khi cấp phiên từ link. Redirect bằng `replace` đến đường dẫn DG-04 đã xác nhận. Thêm `no-store`, `no-referrer` và cấu hình log để URL nguyên token không xuất hiện trong log.
- [ ] Màn DG-04 dùng phiên đánh giá cho ba API theo ID và đọc lại `status` để điều khiển chế độ nhập/xem. Link không hợp lệ hoặc đã hết hạn hiển thị “Liên kết đánh giá không hợp lệ hoặc đã hết hạn. Vui lòng liên hệ cán bộ phụ trách để được cấp lại.” Khi trình duyệt đang dùng tài khoản khác, hiển thị hướng dẫn chuyển tài khoản hoặc mở cửa sổ riêng tư.
- [ ] Tạo seed chạy lại được cho hai đợt cùng ứng viên và ánh xạ mẫu. Dùng script mock hiện tại để lấy URL. Cập nhật OpenAPI với service key, định dạng request/response, mã lỗi và ba thao tác nhận phiên giới hạn. Ghi hướng dẫn chạy, dữ liệu mẫu và ảnh màn nhập, chỉ xem, link lỗi. Che token trong ảnh và tài liệu.
- [ ] Chạy `npm run type-check`, `npm run lint`, `npm run build` và ca Playwright TT-04. Chạy lại đường cấp/mở/gửi từ script mock qua gateway thật và kiểm hash trong DB. Commit, mở draft PR vào `test` theo quy ước `[TT-04]`, rồi kiểm tra base, mô tả PR và bằng chứng nghiệm thu.
