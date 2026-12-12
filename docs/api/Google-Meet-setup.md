# Google Meet — tài khoản tuyển dụng chung

> Legacy: mô hình tài khoản chung toàn hệ thống đã được thay bằng [Google Meet theo công ty](Company-Google-Meet.md). Backend hiện dùng cấu hình OAuth do Admin lưu và credential từng công ty do HR cấp quyền; không dùng global refresh token trong tài liệu này. Giữ phần dưới để đối chiếu triển khai cũ, không thực hiện bước bật global provider trên phiên bản mới.

Phương án 3 dùng Google Meet REST API để tạo phòng. Ứng dụng vẫn quản lý giờ phỏng vấn, email/ICS, nhắc 24 giờ/1 giờ, đổi/hủy lịch và phân quyền. Một tài khoản Google tổ chức phòng cho toàn bộ HR; người tham gia dùng tài khoản riêng, không chia sẻ mật khẩu tài khoản tuyển dụng.

## Cấu hình

| Biến | Giá trị |
| --- | --- |
| MEET_PROVIDER | mock (mặc định) hoặc google |
| GOOGLE_MEET_CLIENT_ID | OAuth client ID |
| GOOGLE_MEET_CLIENT_SECRET | OAuth client secret |
| GOOGLE_MEET_REFRESH_TOKEN | Refresh token do tài khoản tuyển dụng cấp |
| RIKKEI_MEET_URL / RIKKEI_MEET_SERVICE_KEY | Chỉ dùng cho mock |
| MEET_CONNECT_TIMEOUT_MS / MEET_READ_TIMEOUT_MS | Chỉ điều chỉnh mock; Google cố định connect 2000ms/read 5000ms |

Chế độ google thiếu credential hoặc provider sai làm service không khởi động; không tự chuyển về mock. Secrets chỉ truyền vào recruitment-service trong Compose. Giữ secret ngoài Git, không dùng biến NEXT_PUBLIC_*, không gửi secret/mật khẩu trong chat, không in môi trường hay cấu hình Compose đã nội suy lên log.

## Cấp quyền lần đầu

1. Chuẩn bị tài khoản Google tuyển dụng do công ty kiểm soát. Không dùng service account trực tiếp cho luồng này.
2. Trong Google Cloud project, bật **Google Meet API**.
3. Cấu hình OAuth consent, chọn audience phù hợp tổ chức. Nếu External đang Testing, thêm tài khoản tuyển dụng vào test users. Scope cần cấp là `https://www.googleapis.com/auth/meetings.space.created`.
4. Tạo OAuth client loại **Web application** dành riêng cho kết nối backend. Đăng ký đúng Authorized redirect URI: `http://127.0.0.1:8765/callback`. Đây là callback cục bộ của công cụ vận hành, không phải route gateway/frontend.
5. Đưa client ID và client secret vào môi trường của terminal đang dùng; không đưa giá trị thật vào dòng lệnh lưu lịch sử. Tạo trước thư mục cá nhân bảo mật ở ngoài mọi Git repo.
6. Chạy từ checkout có công cụ:

```powershell
$env:GOOGLE_MEET_CLIENT_ID = Read-Host 'OAuth client ID'
$env:GOOGLE_MEET_CLIENT_SECRET = Read-Host 'OAuth client secret' -MaskInput
python scripts/google-meet-oauth.py --output "$env:USERPROFILE/meet-refresh-token.json"
```

Công cụ mở trình duyệt. Chọn đúng tài khoản tuyển dụng và đồng ý cấp quyền. Callback chỉ nghe 127.0.0.1:8765, xác minh state, dùng PKCE S256, chờ tối đa 300 giây. Nếu port bận, đóng tiến trình chiếm port rồi chạy lại; không thay URI tùy ý. Chỉ chạy công cụ khi bạn chủ động cần cấp quyền, không chạy như một tác vụ nền.

Token được ghi thành JSON mới ngoài repo, không ghi đè file có sẵn. Trên Windows, file được tạo bằng CREATE_NEW với DACL bảo vệ chỉ cấp quyền cho SID của người chạy và không cho mở handle đọc trong khi đang ghi; không có giai đoạn file nhận ACL kế thừa. Công cụ từ chối filesystem không hỗ trợ ACL bền vững. POSIX tạo file bằng mode 0600. Nếu không bảo mật file được, công cụ hủy lưu. Output không hiển thị token hoặc secret. Nếu cần cấp quyền lại, chọn tên file mới.

## Bật provider Google

Nạp các giá trị từ kho bí mật của môi trường triển khai. Ví dụ với PowerShell 7 và file riêng do bước trên sinh ra:

```powershell
$env:GOOGLE_MEET_REFRESH_TOKEN = (Get-Content "$env:USERPROFILE/meet-refresh-token.json" -Raw | ConvertFrom-Json).refresh_token
$env:MEET_PROVIDER = 'google'
docker compose --env-file .env up -d --build recruitment-service
```

Client ID và secret cũng phải còn trong môi trường của lệnh Compose hoặc được cung cấp bằng cấu hình bí mật riêng. Với cách chạy Java ngoài Docker, đặt cùng bốn biến cho tiến trình Java. Không ghi đè .env đang có. Không dùng `docker compose config` không kèm chế độ kiểm tra kín vì output có thể chứa secret.

Backend đổi refresh token lấy access token, cache theo thời hạn Google trả với khoảng đệm 60 giây. HTTP token/Meet không tự retry POST. Token bị thu hồi hoặc invalid_grant cần người vận hành cấp quyền lại và khởi động lại service với token mới; không cần đổi mật khẩu người tham gia.

Khi provider Google hoạt động, backend dành riêng tối đa **2 kết nối DB mỗi instance** cho các transaction provisioning ngắn, bên cạnh pool ứng dụng. Tính thêm dung lượng này khi giới hạn kết nối PostgreSQL. Tất cả truy vấn provisioning, kể cả đọc READY, dùng pool riêng và trả kết nối trước HTTP.

Form OAuth được ghi bằng stream để không lọt vào log body DEBUG của RestClient. Backend tắt JUL logger `sun.net.www.protocol.http.HttpURLConnection` vì logger này có thể ghi Authorization header. Không bật lại raw HTTP/wire tracing trên môi trường có credential; điều này cũng ảnh hưởng trace cùng transport trong tiến trình.

OAuth External đang Testing có thể có refresh token hết hạn sau 7 ngày; refresh token cũng có thể mất hiệu lực vì bị thu hồi hoặc chính sách tổ chức. Chuẩn bị consent/verification phù hợp trước production; không xem token phát triển là kết nối vĩnh viễn. Xem [Google OAuth token expiration](https://developers.google.com/identity/protocols/oauth2#expiration) và [ủy quyền Meet](https://developers.google.com/workspace/meet/api/guides/authenticate-authorize).

## Đặt lịch và trạng thái phòng

Ứng viên chọn khung → kiểm tra quyền, trạng thái và trùng giờ → tạo/lấy lại phòng theo slot → lưu lịch SCHEDULED → gửi xác nhận qua outbox. Không tạo phòng ngay khi HR mới đề xuất các khung giờ.

Google tạo phòng qua [spaces.create](https://developers.google.com/workspace/meet/api/reference/rest/v2/spaces/create). API không có idempotency key trong request. Bảng `recruitment.meet_room_provisions` lưu trạng thái độc lập với transaction lịch:

| Trạng thái | Hành vi |
| --- | --- |
| CREATING | Một request sở hữu attempt_id gọi Google; request khác không tạo thêm |
| READY | Đã lưu space_name/meet_url; retry đúng slot tái sử dụng, kể cả lịch lần trước rollback |
| FAILED | Chắc chắn Google từ chối; thao tác đặt lịch sau được thử tạo lại |
| UNKNOWN | Không biết Google đã tạo chưa; chặn tạo lại đến khi vận hành đối soát |

Chỉ phản hồi HTTP 2xx có JSON hợp lệ hoàn chỉnh được nhận là thành công. Redirect hoặc JSON có dữ liệu thừa bị xem là UNKNOWN. Database ràng buộc định dạng `spaces/<id>` và URL Meet chuẩn cả khi khôi phục thủ công; lỗi nhập link không được chuyển thành READY.

Token lỗi trước khi tạo không để lại CREATING. Google từ chối 400/401/403/404/429 có thể thử lại trong thao tác sau; 401 xóa access token cache. 5xx, mất kết nối/timeout sau gửi hoặc response không hợp lệ được xem là UNKNOWN. Nếu tiến trình dừng hoặc ghi READY lỗi, CREATING quá 120 giây chuyển UNKNOWN khi được truy cập lại; quá hạn không cấp quyền tự gọi lại.

Giao diện vẫn nhận 503/MEET_UNAVAILABLE nếu chưa có phòng xác định; không lưu lịch/mail xác nhận thành công một phần. Không cần migration meet_url của lịch cũ. Mock giữ hành vi trước đây.

## Runbook đối soát UNKNOWN

Chỉ người vận hành có quyền DB mới thực hiện. Không chạy các câu SQL mẫu nguyên xi; thay placeholder theo đúng một slot/attempt và kiểm tra số hàng thay đổi.

1. Xác định slot từ thao tác thất bại. Tra record, đối chiếu vòng/ứng viên trong ứng dụng; bảng provisioning không có FK vì được commit độc lập. Lưu bản sao record cùng người thao tác, thời điểm, lý do trong nhật ký vận hành có kiểm soát.
2. Kiểm tra request cũ đã kết thúc/tiến trình cũ đã dừng trước khi sửa. CREATING còn chạy phải chờ; TTL chỉ là dấu hiệu cần kiểm tra, không chứng minh request đã dừng.
3. Xác minh kết quả với tài khoản tổ chức nếu có thể. Không suy ra phòng từ tiêu đề/thời gian; không có API tìm phòng theo slotId/idempotency key. Nếu biết chính xác space_name, xác minh nó thuộc kết nối này và lấy meetingUri từ Google bằng công cụ vận hành được cấp quyền.
4. Nếu đã xác minh đúng phòng, lưu name/link HTTPS chuẩn của Meet vào record UNKNOWN bằng update có điều kiện; sau đó ứng viên có thể đặt lại đúng slot còn OPEN.
5. Nếu không thể xác định, người vận hành quyết định có chấp nhận khả năng phòng mồ côi để thử tạo mới hay không. Chỉ khi chấp nhận mới reset đúng record UNKNOWN về FAILED. Không reset toàn bảng hoặc READY của lịch đã gửi.

Tra cứu chỉ đọc, không có secret:

```sql
SELECT slot_id, provider, status, attempt_id, created_at, updated_at, space_name, meet_url
FROM recruitment.meet_room_provisions WHERE slot_id = '<slot-uuid>';
```

Ví dụ phục hồi phòng đã xác minh (tự kiểm tra link có dạng https://meet.google.com/abc-defg-hij, không đưa dữ liệu chưa xác minh vào đây):

```sql
BEGIN;
UPDATE recruitment.meet_room_provisions
SET status='READY', space_name='<verified-spaces/name>', meet_url='<verified-meetingUri>',
    updated_at=clock_timestamp()
WHERE slot_id='<slot-uuid>' AND attempt_id='<observed-attempt-uuid>' AND status='UNKNOWN';
-- Phải đúng 1 hàng; nếu 0 hàng thì ROLLBACK và đọc lại.
COMMIT;
```

Hoặc reset có chấp nhận orphan:

```sql
BEGIN;
UPDATE recruitment.meet_room_provisions
SET status='FAILED', space_name=NULL, meet_url=NULL, updated_at=clock_timestamp()
WHERE slot_id='<slot-uuid>' AND attempt_id='<observed-attempt-uuid>' AND status='UNKNOWN';
-- Phải đúng 1 hàng; nếu 0 hàng thì ROLLBACK và đọc lại.
COMMIT;
```

Không tự thử gọi Google trong runbook này. attempt_id mới được tạo bởi lần claim sau; kết quả request cũ bị fence theo attempt/state. Không có cam kết exactly-once qua ranh giới HTTP/DB. Khi hủy lịch, URL cũ không tự bị revoke; đổi lịch dùng slot/phòng mới. Đổi tài khoản chung cần đối chiếu các phòng đang dùng; không xóa hàng READY hoặc chia sẻ lại URL giữa slot.

## Kiểm chứng

Tự động, dùng PostgreSQL test riêng (suite xóa dữ liệu), không dùng DB vận hành:

```powershell
python -m unittest discover -s scripts -p test_google_meet_oauth.py
npm ci --prefix mock
mvn -f server/pom.xml -pl services/recruitment-service -am test
```

Google HTTP/token trong kiểm thử được thay bằng JDK HttpServer cục bộ, không phải Google thật. Tests kiểm tra serialization, Bearer/form, refresh/cache, quyền cấu hình, timeout/lỗi/response sai, đồng thời, rollback, UNKNOWN và lifecycle; mock cũ tiếp tục có live HTTP/SMTP test riêng.

Trước production, thực hiện và lưu kết quả kiểm chứng bằng đúng tài khoản tuyển dụng dự kiến:

- Tạo lịch thật và nhận cùng link ở cả hai bên.
- Người phỏng vấn và ứng viên vào khi tài khoản tổ chức không tham gia; thử tài khoản ngoài tổ chức và trường hợp phải xin vào.
- Thử hai buổi phỏng vấn đồng thời để kiểm tra chính sách/giới hạn của tài khoản chung.
- Kiểm tra đổi/hủy, nhắc lịch và quyền tài khoản tổ chức; xác nhận không vô hiệu hóa URL cũ chỉ bằng việc hủy trong ứng dụng.

Không tự đặt accessType=OPEN để vượt chính sách tổ chức. Nếu không vào được khi chủ vắng mặt, cần chốt vận hành chủ phòng/cấu hình tài khoản với quản trị Google trước phát hành.

**Chưa kiểm chứng Google thật trong quá trình triển khai này:** chưa cấp quyền tài khoản tuyển dụng, chưa tạo phòng Google hoặc gửi email Internet thật. Các test tự động không chứng minh quyền vào phòng của tài khoản thực tế.

Kết quả triển khai và những điểm nhỏ còn lại được ghi trong [báo cáo kiểm chứng](Google-Meet-verification.md).
