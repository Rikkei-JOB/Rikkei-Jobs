# Google Meet theo công ty — hướng dẫn cấu hình và vận hành

## Phân quyền và nơi thao tác

- **Admin** vào `/admin/google-oauth`: cấu hình OAuth client chung của nền tảng, bật/tắt tích hợp. Admin không cấp quyền thay doanh nghiệp.
- **HR** vào `/hr/company/google` (liên kết từ hồ sơ công ty): kết nối tài khoản tuyển dụng riêng của công ty, kết nối lại, thay hoặc ngắt.
- **Staff** không được xem hoặc thay cấu hình OAuth/kết nối công ty.
- Một HR kết nối, mọi HR cùng công ty dùng chung. Không cần role quản trị viên công ty.
- Một Google subject chỉ gắn với một công ty ở trạng thái CONNECTED/RECONNECT_REQUIRED tại một thời điểm. Xung đột trả409 không tiết lộ công ty đang giữ tài khoản.

API lấy companyId từ JWT HR. Khi ứng viên đặt lịch, backend lấy companyId từ application đã kiểm tra quyền; không lấy từ body hoặc JWT ứng viên.

## Chuẩn bị máy chủ

1. Đặt MEET_PROVIDER=google để tạo Meet thật; mock vẫn dành cho local/tests.
2. Cấp khóa AES-256 (32 byte, base64) từ kho bí mật vào GOOGLE_OAUTH_ENCRYPTION_KEY; đặt GOOGLE_OAUTH_KEY_ID (mặc định primary). Không lưu khóa vào Git/DB hoặc in ra log.
3. WEB_BASE_URL phải là origin frontend thực tế (HTTPS ở production). Backend suy ra callback `<WEB_BASE_URL>/hr/company/google/callback`, giao diện Admin hiển thị để sao chép.
4. Restart/deploy recruitment-service với cấu hình mới. Thiếu key ở google mode làm service không khởi động; không fallback về mock hoặc token toàn hệ thống.
5. Dự trù tối đa 2 kết nối PostgreSQL bổ sung mỗi instance cho pool provisioning riêng. Không dùng DB nghiệp vụ khi chạy tests có cleanup.

GOOGLE_MEET_CLIENT_ID/CLIENT_SECRET/REFRESH_TOKEN cũ không còn dùng làm credential backend trong mô hình mới. Không tự chuyển refresh token chung thành kết nối công ty.

## Admin cấu hình một lần

1. Trong Google Cloud project do nền tảng kiểm soát, bật Google Meet API.
2. Thiết lập OAuth consent/audience phù hợp. Với External đang Testing, thêm các tài khoản tuyển dụng dùng thử vào test users; chuẩn bị verification cần thiết khi mở cho doanh nghiệp thực tế.
3. Tạo OAuth client **Web application**, đăng ký đúng redirect URI hiển thị ở trang Admin.
4. Tại trang Google OAuth, nhập Client ID/Client Secret, bật tích hợp và Lưu.
5. Khi cập nhật Client ID phải nhập secret mới. Secret đã lưu không được trả lại; để trống nghĩa giữ secret khi Client ID không đổi.
6. Lưu cấu hình chỉ xác nhận lưu nội bộ, không chứng minh Google đã chấp nhận thông tin; điều này được kiểm tra khi HR cấp quyền.

Scopes: `https://www.googleapis.com/auth/meetings.space.created`, `openid`, `email`. Backend yêu cầu Meet scope có trong token exchange response và email_verified từ userinfo; không tin email do frontend gửi. Nếu chỉ cấp một phần quyền, không thay kết nối cũ.

Đổi secret cùng Client ID giữ credential generation, tăng revision; consent đang mở với revision cũ phải bắt đầu lại. Đổi Client ID tăng generation, công ty phải kết nối lại. Tắt nền tảng chặn tạo phòng mới, giữ link/lịch đã xác nhận; HR vẫn ngắt credential local được.

Tham khảo [Google OAuth web server flow](https://developers.google.com/identity/protocols/oauth2/web-server), [OpenID/userinfo](https://developers.google.com/identity/openid-connect/openid-connect), [Meet authorization](https://developers.google.com/workspace/meet/api/guides/authenticate-authorize).

## HR kết nối tài khoản tuyển dụng

1. Mở Hồ sơ công ty → Kết nối Google Meet doanh nghiệp.
2. Chọn Kết nối Google, đăng nhập tài khoản tuyển dụng do công ty kiểm soát.
3. Cấp đầy đủ quyền được yêu cầu; tránh tài khoản cá nhân có thể mất quyền khi nhân sự nghỉ.
4. Sau callback, trang báo thành công. Về trang kết nối để xem email đang sử dụng.
5. Các HR khác trong cùng công ty đặt lịch bình thường, không kết nối riêng.

Kết nối mới chỉ thay thế kết nối cũ khi token/identity hợp lệ và version/generation còn đúng. Hủy consent, thiếu refresh token, sai state, hết hạn10 phút hoặc Google lỗi không xóa kết nối cũ. Token bị thu hồi chuyển RECONNECT_REQUIRED bằng cập nhật độc lập, có fence theo connection/version.

Thay/ngắt yêu cầu xác nhận. Disconnect chỉ xóa refresh credential local và tăng version; không tự revoke grant Google vì có thể ảnh hưởng các phòng/grant khác. Link lịch sử không tự hết hiệu lực.

## Luồng callback

Frontend dùng Bearer JWT hiện có. authorize trả URL/state, backend lưu hash state, actorId/companyId, expected versions và verifier mã hóa. Trình duyệt chỉ lưu state/context/expiry trong sessionStorage, không lưu Google tokens hoặc secret.

Callback frontend đặt ngoài layout role gate: luôn đọc/xóa code khỏi URL và consume browser attempt kể cả khi đã đăng xuất hoặc đổi vai trò. Chỉ sau khi auth store hydrate mới xác minh đúng HR/actor/công ty và POST complete, không retry mutation tự động. Backend chỉ cho actor/công ty ban đầu, HR active và state PENDING còn hạn. Attempt được claim trước exchange; code/refresh token không được trả về giao diện.

JWT hết hạn hoặc đổi người dùng phải đăng nhập và bắt đầu lại. Không tự resume code sau login. Callback reload không gửi code lần nữa; người dùng về trang kết nối để kiểm tra kết quả thật.

Callback có Cache-Control:no-store, Referrer-Policy:no-referrer, noindex; không thêm analytics, tracking pixel, third-party scripts hoặc request-body logger trên callback.

## Log và bí mật

- Khóa AES nằm ngoài DB; secret/refresh token/PKCE verifier được mã hóa AES-GCM với nonce mới và AAD theo loại record/company/connectionId.
- Audit lưu actor, company, event, version và thời điểm; không lưu payload/token/secret.
- Request DTO có toString redacted để Spring DEBUG không ghi secret hoặc authorization code.
- OAuth form được stream để tránh RestClient DEBUG body logging; JUL logger HttpURLConnection có thể ghi Authorization bị tắt. Không bật lại raw wire tracing với credential thật.
- Next dev bỏ access log callback. Nếu có reverse proxy, bỏ query của callback khỏi log trước sử dụng thật. Ví dụ Nginx tạo log format dùng `$uri` thay `$request_uri`/`$request` và áp dụng cho callback; không log request body. Không chạy thay đổi proxy trên môi trường đang phục vụ nếu chưa được triển khai theo quy trình của môi trường đó.
- Không dùng `docker compose config` xuất toàn bộ nội dung có secret ra terminal/log; dùng `config --quiet` để kiểm tra cú pháp.

## Đổi khóa mã hóa

GOOGLE_OAUTH_PREVIOUS_KEYS là JSON mapping keyId -> base64 key cũ, chỉ đặt trong secret store; bỏ trống khi không có. Envelope có phiên bản và keyId; khóa mới chỉ dùng ghi mới, khóa cũ dùng đọc envelope cũ. Dùng keyId mới mỗi lần đổi key, không tái sử dụng keyId cho bytes khác.

Trước khi bỏ key cũ: backup DB và key bằng cơ chế riêng của môi trường, duy trì key cũ trong keyring, re-encrypt các ciphertext bằng service crypto với AAD nguyên gốc (platform-google-oauth; connection:<company>:<connectionId>; attempt:<company>:<stateHash>), đối chiếu decrypt/đếm số envelope cũ, rồi mới bỏ key cũ. Không đưa plaintext vào SQL hoặc log. Không tự chạy re-encryption trong migration/startup. Mất key không phục hồi được credential; Admin/HR phải cấu hình/cấp quyền lại.

## Phòng họp và các tình huống đồng thời

Sau khi ứng viên chọn khung: kiểm tra quyền/trùng lịch → đọc snapshot kết nối đúng công ty → tạo/reuse room theo slot và owner → lưu outcome độc lập → khóa config rồi connection, re-check version/generation → lưu lịch/outbox trong transaction đặt lịch.

- READY của đúng connection được dùng lại sau rollback.
- Google timeout/5xx/redirect/JSON lỗi: UNKNOWN, không POST tạo lại mù.
- Disconnect/thay tài khoản giữa lúc Google đang tạo: outcome vẫn lưu đúng owner, nhưng lịch không được xác nhận với connection đã thay đổi. HR cần đề xuất slot mới khi owner thay đổi; không gắn phòng cũ sang account mới.
- Config/company locks cuối giữ tới commit; không giữ chúng qua HTTP Google.
- Phòng của tài khoản chung cũ được V18 đánh dấu legacy_unassigned. Không đoán owner hoặc tự gán theo tài khoản mới. Lịch cũ vẫn hiển thị link đúng quyền; booking mới gặp room chưa đối soát phải được HR xử lý.
- Chỉ đối soát UNKNOWN bằng một slot/attempt xác định và metadata owner đã xác minh. Không reset toàn bảng; không xóa dấu legacy hoặc thay companyId/connectionId để vượt owner fence.

Xem nguyên tắc UNKNOWN ở [hướng dẫn legacy](Google-Meet-setup.md); những bước cấu hình global token/công cụ localhost trong tài liệu đó đã được thay thế bởi luồng Admin/HR này.

## Kiểm thử và điều kiện trước production

Tự động: Google stub cục bộ, MockMvc/PostgreSQL test riêng, Playwright fixtures; không tạo Meet hoặc email Internet thật.

```powershell
mvn -f server/pom.xml -pl services/recruitment-service -am test
python -m unittest discover -s scripts -p test_google_meet_oauth.py
npm --prefix web run type-check
npm --prefix web run lint
npm --prefix web run build
npm --prefix web run test:e2e -- company-google-meet.spec.ts ut06-interviews.spec.ts interview-slot-manager.spec.ts
```

Cần môi trường được cấp quyền để kiểm chứng live: Admin config, hai công ty với hai Google account khác nhau, chọn lịch/nhận mail, user ngoài Workspace, chủ phòng vắng mặt, hai buổi đồng thời và đổi/ngắt/reconnect.

Tài khoản Google riêng không tự ngăn người có link của công ty khác yêu cầu vào phòng. Quyền admission thuộc Google Meet và chính sách doanh nghiệp; không tự đổi accessType sang OPEN. Không có Calendar sync hoặc tự revoke link khi hủy.

Kết quả kiểm chứng, các quyết định và điểm nhỏ còn lại: [báo cáo triển khai](Company-Google-Meet-verification.md).
