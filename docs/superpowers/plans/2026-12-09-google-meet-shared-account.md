# Google Meet Shared Recruiting Account Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Tạo phòng Google Meet bằng một tài khoản tuyển dụng chung khi ứng viên xác nhận lịch.

**Architecture:** Giữ MeetRoomClient và hợp đồng đặt lịch đồng bộ, chọn mock/google bằng cấu hình. Google client dùng OAuth refresh token và RestClient; kết quả phòng theo slot được lưu bằng transaction riêng để tái sử dụng sau rollback. Email/ICS và nhắc lịch dùng luồng sẵn có.

**Tech Stack:** Java 21, Spring Boot, RestClient, JdbcTemplate/TransactionTemplate, PostgreSQL/Flyway, JUnit 5, HttpServer stub, Python standard library cho công cụ OAuth cục bộ.

**Spec:** `docs/superpowers/specs/2026-12-09-google-meet-shared-account-design.md` — người dùng duyệt ngày 09/12/2026.

## Global Constraints

- Một tài khoản Google tuyển dụng chung cho toàn hệ thống; không kết nối Google riêng từng HR.
- Giữ `MeetRoomClient.create(UUID slotId, String title, Instant startAt, Instant endAt): String` và API pick đồng bộ.
- Scope `https://www.googleapis.com/auth/meetings.space.created`; không thêm Calendar/Drive SDK.
- Provider mặc định mock; google thiếu cấu hình phải lỗi rõ, không fallback.
- Không sửa `.env` hiện có; secret/token không vào Git, frontend, exception hoặc log.
- Không tự retry POST tạo phòng khi kết quả chưa rõ; không cam kết exactly-once giữa Google và DB.
- Không thay đổi luồng đổi/hủy lịch, outbox, ICS và nhắc 24 giờ/1 giờ; không thêm API quản trị.

## Review Focus

1. Hai caller hoặc nhiều instance cùng slot: chỉ một lần gọi Google, caller còn lại không tạo phòng mới (Task 2/3).
2. Google đã tạo phòng nhưng response mất hoặc lưu DB lỗi: UNKNOWN, không tự gọi lại (Task 2/3).
3. Token hết hạn trong request đồng thời: refresh có khóa trong instance, không lộ token khi bị thu hồi (Task 1).
4. Response thành công nhưng JSON/URL không hợp lệ: không gửi mail hoặc xác nhận lịch bằng dữ liệu sai (Task 1/3).
5. Phòng READY tồn tại nhưng đặt lịch rollback hoặc slot bị hủy: retry cùng slot dùng lại phòng, không bỏ qua kiểm tra quyền/trạng thái lịch (Task 3).

## Bản đồ file

Các đường dẫn Java bên dưới tương đối với `server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment/`; test tương đối với `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/`.

- `client/GoogleMeetTokenClient.java`: làm mới và cache access token.
- `client/GoogleMeetApi.java`: HTTP tạo space, validate response và phân loại lỗi.
- `client/GoogleMeetRoomClient.java`: phối hợp token, claim và kết quả; implement MeetRoomClient.
- `client/HttpMeetRoomClient.java`: chỉ thêm điều kiện provider mock, giữ constructor và hành vi cũ.
- `config/GoogleMeetProperties.java`, `config/MeetProviderConfiguration.java`: cấu hình provider và validation.
- `service/MeetRoomProvisioningStore.java`: JDBC, trạng thái và transaction riêng.
- `src/main/resources/db/migration/V17__google_meet_rooms.sql`: bảng ánh xạ phòng; kiểm tra lại số migration chưa bị dùng trước khi tạo.
- `src/main/resources/application.yml`, `.env.example`, `compose.yaml`: cấu hình; secret Google chỉ truyền vào recruitment-service.
- `scripts/google-meet-oauth.py`, `scripts/test_google_meet_oauth.py`: OAuth localhost cho người vận hành và kiểm tra state/output.
- `docs/api/Google-Meet-setup.md`, `docs/api/UT-06-interview-scheduling.md`: thiết lập, recovery và điều kiện kiểm chứng thật.
- Tests mới: `GoogleMeetTokenClientTest`, `GoogleMeetApiTest`, `MeetProviderConfigurationTest`, `MeetRoomProvisioningStoreTest`, `GoogleMeetSchedulingTest`.
- Tests hiện có: `ApplicationIntegrationSupport`, `InterviewLiveFlowTest` — thêm cleanup bảng mới nếu cần; không mở rộng kiểm thử frontend không liên quan.

## Chuẩn bị thực thi

- [x] Đọc spec, hướng dẫn repo và các skill thực thi/coding phù hợp. Dùng `using-git-worktrees` để kiểm tra môi trường và tạo checkout cô lập nếu cần; nếu tạo, đặt dưới `C:/Users/ADMIN/.codex/worktrees/<name>/rikkei-jobs`, nhánh `codex/google-meet-shared-account`, gắn checkout với chat bằng create_attachment.
- [x] Kiểm tra Java/Maven, Python và Docker; chỉ dùng PostgreSQL test riêng qua Testcontainers hoặc UT01_TEST_DB_* (suite xóa dữ liệu). Không đổi cấu hình production để chạy test.
- [x] Đọc skill API simulation trước khi xây kiểm thử HTTP phụ thuộc Google; dùng stub cục bộ, không gọi Google thật bằng credential ngầm tìm thấy trên máy. Không thay HTTP contract public.

### Task 1: OAuth và HTTP client Google

**Interfaces:** `GoogleMeetTokenClient.accessToken(): String`; `GoogleMeetApi.create(String accessToken): GoogleMeetApi.Space` với `record Space(String name, String meetingUri)`; `GoogleMeetApi.CreateFailure` có `boolean uncertain()`; không chứa payload/token trong message.

- [x] Viết tests: token request dùng form refresh_token, client_id, client_secret; cache token theo Clock, refresh sớm 60 giây và không cache token có expires_in không hợp lệ. `concurrentRefreshUsesSingleTokenRequest` kiểm tra 8 caller dùng chung một refresh; `revokedRefreshTokenDoesNotLeakSecrets` kiểm tra invalid_grant và exception không có secret.
- [x] Viết tests API: đúng POST `/v2/spaces`, Bearer header; body `{}` dùng chính sách mặc định của tài khoản. `acceptsGoogleMeetUri` kiểm tra `https://meet.google.com/abc-defg-hij`; reject http, userinfo, host giả `meet.google.com.example.org`, JSON lỗi/thiếu name/meetingUri. Space name phải có dạng `spaces/<id>`.
- [x] Chạy `mvn -f server/pom.xml -pl services/recruitment-service -am test "-Dtest=GoogleMeetTokenClientTest,GoogleMeetApiTest" -Dsurefire.failIfNoSpecifiedTests=false`; xác nhận đỏ do lớp/hành vi chưa tồn tại.
- [x] Implement lớp trên bằng RestClient/Clock, timeout connect 2000ms/read 5000ms cho cả token và Meet, không HTTP retry/redirect tự động. Production cố định URL `https://oauth2.googleapis.com/token` và `https://meet.googleapis.com`; test inject client trỏ localhost, không mở endpoint override qua môi trường production.
- [x] Phân loại: token lỗi xảy ra trước POST nên chắc chắn chưa tạo phòng; Meet 400/401/403/404/429 là từ chối xác định, FAILED; timeout, IO, 5xx, phản hồi bất thường hoặc malformed 2xx là uncertain. Không retry 401 bằng POST lần nữa trong cùng thao tác; lần pick sau có thể refresh lại. Response body Google không đưa ra thông báo người dùng.
- [x] Chạy lại lệnh test trên, yêu cầu PASS; commit các file Task 1 bằng `feat: add Google Meet OAuth and HTTP clients`.

### Task 2: Lưu claim và kết quả bền vững theo slot

**Interfaces:** `MeetRoomProvisioningStore.claim(UUID slotId): Claim`, `ready(UUID slotId, UUID attemptId, GoogleMeetApi.Space space): void`, `fail(UUID slotId, UUID attemptId, boolean uncertain): void`. `record Claim(State state, UUID attemptId, String meetUrl)`; State gồm CREATING/READY/UNKNOWN/FAILED. Chỉ claim mới trả CREATING kèm attemptId cho caller được phép gọi; đang xử lý trả exception riêng để không nhầm quyền sở hữu.

- [x] Viết tests PostgreSQL: unique slot, 2 caller chỉ 1 claim, READY sống sau outer rollback; claim CREATING còn hạn không cho caller thứ hai gọi; sau 120 giây chuyển UNKNOWN, không reclaim. `staleAttemptCannotOverwriteRecovery` kiểm tra attemptId fence; FAILED claim lại với attemptId mới; UNKNOWN bị chặn.
- [x] Chạy focused Maven như Task 1 với `-Dtest=MeetRoomProvisioningStoreTest`, xác nhận đỏ.
- [x] Thêm migration tạo `recruitment.meet_room_provisions`: slot_id UUID primary key (không FK tới slot để tránh inner transaction chờ outer transaction), provider, status, attempt_id, created_at, updated_at, space_name, meet_url; CHECK trạng thái/READY đủ thông tin. Không lưu secret. Mock không ghi bảng này. Thêm cleanup test trước khi xóa slots.
- [x] Implement store bằng JdbcTemplate và TransactionTemplate REQUIRES_NEW; claim insert-if-absent, row lock và transition trong transaction ngắn. Dùng DB timestamp cho TTL 120 giây tránh lệch clock giữa instance. Ghi READY/FAILED/UNKNOWN phải khớp attemptId và CREATING; không cập nhật đè dữ liệu recovery.
- [x] Nếu lưu READY lỗi, không đánh dấu FAILED hoặc gọi Google tiếp; claim còn CREATING và sẽ thành UNKNOWN. TTL không cấp quyền retry. Không giữ khóa bảng provisioning qua HTTP.
- [x] Chạy lại focused test, yêu cầu PASS; commit `feat: persist Google Meet provisioning outcomes`.

### Task 3: Ghép provider vào luồng đặt lịch

**Interfaces:** `GoogleMeetRoomClient implements MeetRoomClient` dùng Task 1/2; `GoogleMeetProperties` mang clientId/clientSecret/refreshToken; provider config chọn duy nhất một MeetRoomClient.

- [x] Viết `MeetProviderConfigurationTest`: mặc định mock; google đủ credential chỉ có GoogleMeetRoomClient; google thiếu từng biến hoặc provider lạ phải fail startup, không in credential. Giữ `new HttpMeetRoomClient(...)` hiện tại dùng được trong unit test.
- [x] Viết `GoogleMeetSchedulingTest` không kế thừa MockBean MeetRoomClient: dùng Google provider thật với token/Meet HttpServer stub và DB test. Kiểm tra pick thành công, link lưu và outbox cho hai bên; pick lặp chỉ 1 POST; READY tái dùng sau outer rollback; timeout/5xx/invalid response không lịch và không mail xác nhận; pick lại UNKNOWN không POST; từ chối 429 cho phép thao tác lần sau. Kiểm tra lỗi token không để claim CREATING kẹt bằng cách lấy token trước claim.
- [x] Thêm tests concurrent create trực tiếp và crash-window; dùng latch thay sleep. Sau tạo READY, hủy/đổi slot rồi pick cũ vẫn 409, không vượt kiểm tra InterviewSchedulingService.
- [x] Chạy focused tests trên và xác nhận đỏ; implement wiring, GoogleMeetRoomClient.create theo sequence token → claim → API → ready → URL. READY có thể trả ngay trước refresh token nếu đọc store cho biết READY; không cần credential còn hiệu lực để trả lịch/phòng đã tạo. Giữ error public `503/MEET_UNAVAILABLE` an toàn; message UNKNOWN hướng người dùng liên hệ HR, không khuyến khích thử tạo liên tục.
- [x] Thêm env `MEET_PROVIDER=mock`, `GOOGLE_MEET_CLIENT_ID`, `GOOGLE_MEET_CLIENT_SECRET`, `GOOGLE_MEET_REFRESH_TOKEN`; cấu hình Google bean chỉ khởi tạo ở google. `.env.example` để secret trống. Compose truyền các biến này riêng recruitment-service, không vào x-backend-env dùng chung.
- [x] Chạy focused Maven với `-Dtest=GoogleMeetSchedulingTest,MeetProviderConfigurationTest,MeetRoomClientTest,InterviewSchedulingApiTest,InterviewSchedulingConcurrencyTest,InterviewLifecycleTest,InterviewNotificationWorkerTest,InterviewReminderJobTest,InterviewCalendarWriterTest,SmtpInterviewMailSenderTest`; yêu cầu PASS.
- [x] Commit `feat: enable shared-account Google Meet provider`.

### Task 4: Thiết lập OAuth, recovery và kiểm chứng cuối

**Interfaces:** `python scripts/google-meet-oauth.py --output <untracked-private-file>`; đọc client ID/secret từ env, callback cố định loopback `http://127.0.0.1:8765/callback` được đăng ký trong OAuth client. Không tạo HTTP endpoint trong ứng dụng.

- [x] Viết unittest script: state thiếu/sai không đổi code lấy token; callback OAuth error/timeout không ghi secret; thành công ghi refresh token vào file mới ngoài repo, không overwrite, permission giới hạn theo OS; stdout không chứa token. Dùng PKCE S256, state ngẫu nhiên, timeout callback 300 giây và HTTP timeout 10 giây; chỉ lắng nghe 127.0.0.1, kiểm tra host/path/state trước đổi code.
- [x] Chạy `python -m unittest discover -s scripts -p test_google_meet_oauth.py` xác nhận đỏ; implement bằng standard library. Chỉ in URL cấp quyền và đường dẫn file kết quả; chỉ mở trình duyệt do người vận hành chạy chủ động.
- [x] Viết hướng dẫn bật Meet API, OAuth consent/test users hoặc cấu hình production phù hợp, scope, offline consent, redirect URI và chạy script. Không hứa refresh token tồn tại mãi; hướng dẫn cấp quyền lại khi invalid_grant. Không hướng dẫn dán secret vào chat/Git hay chạy `docker compose config` làm lộ secret.
- [x] Runbook UNKNOWN: tra slot/attempt/thời điểm; không tự tìm phòng theo tiêu đề vì API không có cơ chế idempotency đó. Sau kiểm tra provider, backup record và cập nhật có điều kiện theo slotId/attemptId/status để READY với space/link đã xác minh; nếu không thể đối soát, operator có thể reset về FAILED có kiểm soát và ghi nhận khả năng orphan. Không bulk reset, không sửa khi request còn chạy. Hủy lịch không revoke link. Sau đổi tài khoản không tự tái sử dụng phòng cho slot mới.
- [x] Cập nhật UT-06 cho cả mock/google, liên kết hướng dẫn, giữ rollback và lịch đồng bộ. Ghi checklist live có người tổ chức vắng mặt, người ngoài tổ chức, hai buổi đồng thời; không đổi accessType sang OPEN để lách chính sách. Nếu chưa có credential/không thử live được, ghi rõ chưa kiểm chứng và không tuyên bố sẵn sàng production.
- [x] Chạy unittest script và toàn bộ backend: `mvn -f server/pom.xml -pl services/recruitment-service -am test`. Đảm bảo mock dependencies đã cài (`npm ci --prefix mock` nếu thiếu) vì InterviewLiveFlowTest chạy mock thật. Yêu cầu không failure/error; không cần build frontend nếu không đổi frontend.
- [x] Kiểm tra `git diff --check`, staged diff không chứa secret, chỉ stage file task; commit `docs: add Google Meet setup and recovery guide` cùng công cụ và test.
- [x] Review thay đổi toàn nhánh theo skill thực thi, báo kết quả test, giới hạn live và các biến người dùng cần cấu hình. Không tự cấp quyền Google, gửi email thật hay triển khai production.

## Self-review

Đã đối chiếu spec: lựa chọn provider/OAuth (Tasks 1/3/4), đồng bộ và transaction độc lập (Tasks 2/3), recovery UNKNOWN (Tasks 2/4), email/lifecycle hồi quy (Task 3), thiết lập và kiểm chứng live (Task 4). Các chữ ký bên trên giữ nhất quán; không thay public API, không xây worker tạo phòng hoặc UI mới.

## Kết quả thực thi

Hoàn tất triển khai và kiểm chứng; xem `docs/api/Google-Meet-verification.md`. Sau review, store dùng pool Hikari riêng tối đa 2 kết nối mỗi instance và mọi query đi qua transaction riêng. Constructor nhận DataSourceProperties thay cho JdbcTemplate/manager dùng chung. Chưa thực hiện Google consent hoặc kiểm chứng live.
