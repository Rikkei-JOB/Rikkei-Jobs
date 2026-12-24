# Company Google Meet OAuth Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking. Preserve the user's chosen native execution method; one independent review after implementation.

**Goal:** Admin quản lý OAuth nền tảng; HR kết nối một tài khoản tuyển dụng riêng cho công ty, dùng chung cho các HR cùng công ty.

**Architecture:** Mở rộng Google provider trong recruitment-service bằng cấu hình OAuth chung và credential mã hóa theo companyId. Tái sử dụng JWT/role guards, luồng đặt lịch, outbox và provisioning đã có. UI thêm trang Admin OAuth và trang HR Google; không sửa vai trò Staff hay thêm company-admin.

**Tech Stack:** Java 21/Spring Boot/PostgreSQL/Flyway/RestClient; Next.js 16/React 19/TanStack Query/Axios; JUnit/HttpServer/PostgreSQL test riêng và Playwright.

**Spec:** `docs/superpowers/specs/2026-12-10-company-google-meet-design.md`; thay thế mô hình chung toàn nền tảng của spec 09/12. Chi tiết kỹ thuật là đề xuất cần duyệt cùng plan.

## Hiện trạng và điểm bắt đầu
- Checkout hiện tại: nhánh test, HEAD b2daa65; chưa chứa Google provider.
- Nhánh codex/google-meet-shared-account tại 587b13c có provider, secure token transport, provisioning riêng, V17, OAuth script và tests đã chạy. Không tự merge vào test để lấy mã.
- Khi thực thi, tạo nhánh codex/company-google-meet từ 587b13c (xác minh commit/worktree thực tế trước), mang hai tài liệu mới sang nhánh đó. Tạo worktree dưới C:/Users/ADMIN/.codex/worktrees/company-google-meet/rikkei-jobs và create_attachment.
- /admin/settings hiện redirect sang /admin/skills; không ghi đè redirect. Thêm /admin/google-oauth riêng. HR hiện quản lý hồ sơ ở /hr/company; thêm link sang /hr/company/google để không trộn form hồ sơ.
- AuthPrincipal đã chứa userId/role/companyId; frontend API gắn Bearer từ auth store, không phải phiên OAuth cookie. Đọc web/AGENTS.md, DESIGN.md và Next docs cục bộ trước khi sửa frontend.

## Global Constraints
- Admin nền tảng quản lý cấu hình Google OAuth chung.
- HR quản lý một kết nối Google tuyển dụng cho công ty mình; các HR cùng công ty sử dụng chung.
- Staff không được quản lý OAuth chung hoặc kết nối Google của doanh nghiệp.
- Không thêm role quản trị viên công ty.
- Không trả token/secret về giao diện, không lưu chúng trong browser storage hoặc log.
- Giữ mock để test/dev; google chưa kết nối phải báo lỗi rõ, không fallback tài khoản toàn nền tảng.
- Giữ kiểm tra quyền/trùng giờ trước tạo phòng; giữ READY/UNKNOWN, attempt fence và pool provisioning riêng tối đa 2 kết nối/instance.
- Kiểm thử tự động chỉ gọi Google stub; consent/Meet/email Internet thật là bước vận hành riêng.

## Review Focus
1. HR công ty A sửa state/id/body để kết nối hoặc tạo phòng cho B: bị chặn (Tasks 2/3).
2. Hai HR thay/ngắt kết nối đồng thời, callback cũ quay lại hoặc Admin đổi OAuth client: version fence, không ghi đè (Tasks 1/2/3).
3. OAuth callback khi JWT hết hạn, HR bị khóa, state mất/hết hạn hoặc code đã dùng: không thay kết nối, không lộ code/token (Tasks 2/4).
4. Ngắt/đổi tài khoản khi Google đang tạo phòng: kết quả được gắn đúng owner/version; không email/link sai công ty (Task 3).
5. Secret cập nhật một phần, key mã hóa sai, invalid_grant hoặc không được cấp refresh token: fail closed, giữ kết nối cũ khi replacement chưa thành công (Tasks 1/2).

## File map
Java paths dưới recruitment-service/src/main/java/com/rikkei/jobs/recruitment; tests dưới recruitment-service/src/test/java/com/rikkei/jobs/recruitment.
- config/GoogleOAuthCrypto.java: AES-GCM và keyId; dùng java.crypto, không viết crypto primitive.
- service/GoogleOAuthSettingsService.java + controller/AdminGoogleOAuthController.java: cấu hình Admin, revision và audit.
- service/CompanyGoogleConnectionService.java + controller/HrGoogleConnectionController.java: consent attempts, version, kết nối/ngắt.
- client/GoogleOAuthClient.java: authorization code exchange, userinfo, refresh; tái dùng HTTP factory bảo mật từ nhánh trước.
- client/GoogleMeetRoomClient.java, GoogleMeetTokenClient.java, MeetRoomClient.java; service/InterviewSchedulingService.java, MeetRoomProvisioningStore.java: token và phòng theo company/owner.
- config/MeetProviderConfiguration.java, config/security/RecruitmentSecurityConfig.java: provider wiring và endpoint guards.
- resources/db/migration/V18__company_google_oauth.sql: config/connections/attempts/audit và owner metadata provisioning. Xác minh số migration chưa dùng trước khi tạo.
- resources/application.yml, root .env.example, compose.yaml: khóa mã hóa và origin/callback; bỏ global refresh-token ở google mode mới.
- web/src/services/google-meet.service.ts, interface/google-meet.ts, hooks/use-google-meet.ts.
- web/src/app/components/admin/admin-google-oauth.tsx; (pages)/(app)/admin/google-oauth/page.tsx.
- web/src/app/components/company/company-google-connection.tsx; (pages)/(app)/hr/company/google/page.tsx; (pages)/(google-oauth)/hr/company/google/callback/page.tsx ngoài layout role gate; thêm link ở hr/company/page.tsx.
- web/src/config/menu.ts: thêm mục Admin Google OAuth; web/src/app/components/layout/role-shells.tsx đã tiêu thụ ROLE_MENU/ROLE_NAV_GROUPS, chỉ sửa shell nếu cần breadcrumb.
- docs/api/company-google-meet-openapi.yaml, Company-Google-Meet.md, Google-Meet-setup.md; web/e2e/company-google-meet.spec.ts.
- Tests mới: GoogleOAuthSettingsApiTest, GoogleOAuthCryptoTest, CompanyGoogleConnectionApiTest, CompanyGoogleMeetSchedulingTest; mở rộng GoogleMeetTokenClientTest/GoogleMeetApiTest và provisioning tests hiện có.

## Contract đề xuất (đường dẫn trực tiếp dưới /recruitment; gateway thêm /api/v1)
Admin: GET/PUT /admin/integrations/google-oauth.
GET trả enabled,clientId,secretConfigured,redirectUri,revision,updatedAt; không trả secret. PUT nhận expectedRevision,enabled,clientId,clientSecret?; bỏ trống secret nghĩa giữ nguyên. Thay clientId bắt buộc nhập secret mới. redirectUri do server suy ra từ WEB_BASE_URL + /hr/company/google/callback, chỉ đọc. Config readiness đòi hỏi khóa mã hóa hợp lệ.
HR: GET /companies/me/integrations/google; POST .../authorize; POST .../complete; DELETE ... .
GET trả status,email,version,connectedAt,updatedAt; không token. authorize nhận expectedVersion,mode CONNECT|RECONNECT|REPLACE,confirmReplace; trả authorizationUrl,state,expiresAt. complete nhận code,state; DELETE nhận expectedVersion,confirm=true.
Không nhận companyId từ request. STAFF/CANDIDATE không được dùng; ADMIN không được thay token của công ty. Mọi request mutation xác minh role/membership/HR active; sai role403, stale409, state sai/hết hạn400, Google dependency503. Lỗi cấu hình/chưa kết nối dùng409 với code GOOGLE_NOT_CONFIGURED/GOOGLE_NOT_CONNECTED, không biến thành401 đăng xuất.
Scopes: meetings.space.created + openid + email; lấy email/sub/email_verified từ Google userinfo bằng access token vừa exchange, không tin email client gửi. Tài khoản không bắt buộc cùng domain công ty: HR chịu trách nhiệm chọn tài khoản tuyển dụng hợp lệ.

### Task 1: Kho cấu hình Admin và mã hóa
**Interfaces:** GoogleOAuthSettingsService.get(AuthPrincipal); update(AuthPrincipal,UpdateSettings): SettingsView. GoogleOAuthCrypto.encrypt(String plaintext,String aad): EncryptedValue; decrypt(EncryptedValue,String aad): String. SettingsView chỉ gồm các field GET ở contract.
- [x] Viết test đỏ: ADMIN PUT/GET thành công, HR/STAFF bị403; optimistic revision409; secret không trả lại; đổi clientId thiếu secret400; giữ secret khi field bỏ trống; ciphertext không chứa plaintext, decrypt sai key/AAD bị từ chối. Audit không chứa secret.
- [x] Chạy mvn -f server/pom.xml -pl services/recruitment-service -am test "-Dtest=GoogleOAuthSettingsApiTest,GoogleOAuthCryptoTest" "-Dsurefire.failIfNoSpecifiedTests=false"; xác nhận FAIL vì feature thiếu.
- [x] Implement V18 và services/controller. Singleton google_oauth_settings có encrypted secret, keyId, revision, credentialGeneration; connection theo company UUID có connectionId/googleSub/email/refresh ciphertext/status/version/config generation. OAuth attempts có hashState, actor/company/expected versions/nonce/verifier ciphertext/expiresAt/status. Audit chỉ metadata. Không tạo FK liên service.
- [x] Dùng AES-GCM 256-bit, nonce ngẫu nhiên 12 byte mỗi lần; AAD chứa loại record/company/connectionId; GOOGLE_OAUTH_ENCRYPTION_KEY và GOOGLE_OAUTH_KEY_ID nằm ngoài DB/Git. Google mode thiếu key báo lỗi readiness; có runbook đổi key/re-encrypt trước khi loại key cũ.
- [x] Admin đổi secret cùng clientId tăng revision nhưng giữ credentialGeneration; đổi clientId tăng generation và yêu cầu công ty cấp quyền lại; disable chặn tạo mới, giữ lịch cũ. Frontend không được đặt tùy ý token/authorize endpoints. Lưu xong không tuyên bố Google đã xác minh credentials.
- [x] Chạy lại focused tests PASS, commit feat: add admin Google OAuth settings.

### Task 2: OAuth theo công ty và chống ghi đè
**Interfaces:** CompanyGoogleConnectionService.status(AuthPrincipal): ConnectionView; authorize(AuthPrincipal,AuthorizeRequest): AuthorizationView; complete(AuthPrincipal,CompleteRequest): ConnectionView; disconnect(AuthPrincipal,long expectedVersion): void. GoogleOAuthClient.exchange(code,verifier,redirectUri,settings): TokenResult; userInfo(accessToken): GoogleIdentity.
- [x] Viết test đỏ: HR A kết nối không ảnh hưởng B; STAFF/ADMIN không thay connection; state ràng buộc actor/company, hết hạn10 phút/replay bị chặn; code thiếu refresh token không thay kết nối cũ; userinfo email_verified=false bị từ chối; HR locked sau authorize không complete được; hai HR/config change gây409.
- [x] Chạy CompanyGoogleConnectionApiTest, quan sát FAIL; implement authorize + complete với state 256-bit, PKCE S256, access_type=offline,prompt=consent/select_account. Chỉ gửi clientId đến browser; clientSecret/refreshToken ở backend. Hash state trong DB; giữ expected connectionVersion/configGeneration từ lúc bắt đầu.
- [x] complete yêu cầu Bearer JWT như API bình thường, atomic claim attempt trước HTTP. Exchange code không retry mù; attempt đã dùng không exchange lại. Timeout yêu cầu bắt đầu consent mới. Lưu replacement bằng CAS sau userinfo, không giữ DB transaction qua HTTP Google. Attempt thất bại không hủy connection đang dùng.
- [x] Token lưu mã hóa theo công ty/connectionId; thay tài khoản xoay connectionId, không chỉ sửa email. Không tự revoke token Google khi disconnect vì có thể ảnh hưởng grant khác; xóa credential local, tăng version, audit và dừng tạo mới. Giữ subject/owner metadata lịch sử tối thiểu cần đối soát.
- [x] Ràng buộc googleSub chỉ được gắn một công ty tại một thời điểm (CONNECTED/RECONNECT_REQUIRED); trùng trả409 chung, không tiết lộ công ty đang giữ tài khoản. Test HR B chọn lại Google account đã dùng ở A bị chặn; disconnect A mới cho phép liên kết B. Đây là đề xuất để bảo đảm tài khoản riêng theo công ty.
- [x] Thêm request fixtures và OpenAPI trong docs/api/company-google-meet-openapi.yaml. Chạy focused test PASS, commit feat: connect company recruiting Google accounts.

### Task 3: Chọn credential khi tạo Meet
**Interfaces:** MeetRoomClient.create(UUID companyId,UUID slotId,String title,Instant startAt,Instant endAt): String. Token cache theo companyId+connectionId+configGeneration; invalidateIfCurrent(rejectedAccessToken) để tránh401 cũ xóa cache mới.
- [x] Viết test đỏ: lịch A dùng Bearer A, B dùng B; fake companyId ở pick body không ảnh hưởng; chưa kết nối/invalid_grant chặn create, không fallback. Giữ pick lặp/rollback/timeout/UNKNOWN và saturation regression.
- [x] Chạy CompanyGoogleMeetSchedulingTest cùng GoogleMeetSchedulingTest; sửa tất cả callers/mock tests và HttpMeetRoomClient cho signature mới. companyId lấy từ application đã khóa trong InterviewSchedulingService.pick, không từ AuthPrincipal ứng viên hoặc request.
- [x] Provisioning lưu companyId, connectionId, configGeneration, googleSub tại claim; khóa/READY lookup kiểm tra đúng company. Sau Google thành công vẫn phải persist outcome đúng owner kể cả connection đã đổi; trước commit lịch, re-check generation/version để không gửi phòng của account vừa bị thay/ngắt.
- [x] Nếu READY từ lần đặt lỗi thuộc connection cũ, trả409 GOOGLE_ROOM_OWNER_CHANGED cần HR xử lý; không tự tạo thêm cho cùng slot hoặc gắn owner mới. Phòng đã SCHEDULED vẫn hiện link lịch sử đúng công ty, không tự thay link.
- [x] Re-check cuối phải khóa config rồi connection theo thứ tự thống nhất, giữ đến commit lịch; mutation Admin/HR dùng cùng thứ tự khóa để không có khoảng race sau kiểm tra. Chỉ khóa hai record này sau HTTP, không giữ chúng khi chờ Google. Test disconnect đang đợi khóa không được xen giữa kiểm tra và commit.
- [x] V18 đánh dấu record legacy chưa có tenant/owner là LEGACY_UNASSIGNED (cột migration marker riêng); không đoán owner từ env và không tự reuse cho booking mới. Giữ V17 nguyên checksum nếu đã áp dụng. Có báo cáo/runbook đối soát hoặc đề xuất slot mới; không xóa lịch cũ.
- [x] Cache refresh khóa theo kết nối, DB writes refresh/status fenced theo version; invalid_grant cập nhật RECONNECT_REQUIRED của đúng connection, không hạ trạng thái replacement mới. HTTP501/5xx/timeout/redirect/malformed success tiếp tục UNKNOWN như provider cũ.
- [x] Chạy toàn bộ recruitment tests trên DB riêng PASS, commit feat: scope Meet provisioning to company connections.

### Task 4: Trang Admin và HR, callback phù hợp Bearer auth
**Interfaces:** google-meet.service.ts dùng contract ở trên; hooks cache key chứa companyId và xóa cache khi logout/chuyển user. Không tạo API auth flow song song.
- [x] Viết Playwright đỏ: Admin cấu hình secret dạng password không refill; HR/Staff không truy cập Admin. HR connect/status/reconnect/replace/disconnect; Staff không có UI; xác nhận destructive; stale409 tải lại. Test session switch không lộ email công ty trước.
- [x] Chạy npm --prefix web run test:e2e -- company-google-meet.spec.ts; quan sát FAIL rồi implement routes/components/service/hooks dùng UI tokens hiện tại. Chỉ gửi secret khi Admin nhập giá trị mới; frontend không lưu secret vào storage.
- [x] authorize mở Google bằng điều hướng cùng tab; lưu state/expected context trong sessionStorage (không chứa token). Google redirect đến frontend callback cố định. Callback đọc code/state và ngay lập tức history.replaceState xóa query trước gọi API; so khớp state với sessionStorage và POST complete bằng Bearer JWT.
- [x] Callback không có analytics/third-party scripts, không hiển thị code; đặt Cache-Control:no-store/Referrer-Policy:no-referrer bằng cơ chế Next phù hợp docs hiện tại. Gateway/frontend access logs phải bỏ/redact query của callback. Không retry complete tự động do React double effect/Query mutation; giữ in-flight guard và state một lần.
- [x] Callback JWT hết hạn, đổi user, thiếu browser state hoặc HR locked: không complete; hiện yêu cầu đăng nhập và bắt đầu kết nối lại, không lưu code để tự resume sau login. OAuth denied không làm mất connection cũ. Không open redirect theo returnUrl từ người dùng.
- [x] HR page hiển thị NOT_CONNECTED/CONNECTED/RECONNECT_REQUIRED/PLATFORM_DISABLED và thông báo xử lý409/503; UI bị khóa theo trạng thái công ty, API cũng enforce. HR đang thao tác tài khoản khác hiển thị rõ email hiện tại trước replace/disconnect.
- [x] Kiểm tra type-check/lint, focused Playwright PASS; commit feat: add admin and HR Google connection screens.

### Task 5: Hồi quy xuyên luồng, triển khai và tài liệu
**Files:** docs/api/Company-Google-Meet.md, Google-Meet-setup.md; .env.example, compose.yaml; tests ở các task trước.
- [x] Chạy luồng backend thật + stub Google: Admin setup → HR A/B consent → ứng viên chốt → hai Bearer khác nhau → email/ICS đúng; disconnect A không ảnh hưởng B. Race đổi account/config trong lúc Google trả phòng không được gửi xác nhận sai owner. Không dùng frontend fixture để tuyên bố backend đúng.
- [x] Chạy mvn -f server/pom.xml -pl services/recruitment-service -am test, Python OAuth regression cũ nếu còn hỗ trợ; npm --prefix web run type-check, lint, build; npm --prefix web run test:e2e -- company-google-meet.spec.ts ut06-interviews.spec.ts interview-slot-manager.spec.ts. Tất cả PASS; dùng PostgreSQL test riêng, không DB người dùng.
- [x] Viết hướng dẫn Admin bật API/consent/OAuth client + callback môi trường thực tế, HR chỉ đăng nhập/cấp quyền. Nêu scopes sensitive/verification, Workspace policy, token expiration; cấu hình DB capacity thêm2, key backup/rotation, redaction callback logs. Công cụ localhost cũ chỉ là legacy diagnostic, không có đường đưa global token vào tenant mới.
- [x] Ghi điều kiện live chưa kiểm chứng: hai công ty thật, chủ phòng vắng mặt, khách ngoài tổ chức và hai buổi đồng thời. Tài khoản riêng không đồng nghĩa chặn mọi người có link; không tự bật accessType=OPEN.
- [x] Chạy git diff --check, audit response/log/storage không có secret; commit docs: document company Google Meet setup and recovery.
- [x] Một lượt review độc lập toàn nhánh; fix Critical/Important bằng RED→GREEN rồi suite cuối. Báo kết quả và giới hạn, không tự merge/push/triển khai.

## Self-review
Đã đối chiếu quyền Admin/HR/Staff, không thêm role; tách secret hệ thống và credential công ty; callback có Bearer và browser-state binding; CAS cho nhiều HR/config rotation; provisioning owner được giữ qua rollback/race; có migration legacy, UI và vận hành. Native execution đã được chọn trong chat trước; bàn giao yêu cầu người dùng duyệt plan này, không hỏi lại phương pháp thực thi.

## Kết quả thực thi

Hoàn tất trong nhánh codex/company-google-meet. Báo cáo: docs/api/Company-Google-Meet-verification.md. Một lượt review độc lập và một lượt sửa Important theo RED→GREEN; 401 tuyển dụng +14 common Java tests, 27 Playwright, 10 Python PASS; type/lint/build đã kiểm tra. Một readiness indicator minor được ghi rõ trong báo cáo. Chưa consent Google thật hoặc deploy.
