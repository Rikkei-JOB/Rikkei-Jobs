# Triển khai Rikkei Jobs lên server

Tài liệu này dựng lại toàn bộ hệ thống trên một máy Ubuntu trống: DB, 8 service, gateway, web, mock LMS, HTTPS, sao lưu hằng ngày và cảnh báo lỗi. Làm lần lượt từ mục 1 đến mục 7 là chạy được; các mục sau dùng khi vận hành.

## Dữ liệu mẫu tùy chọn

Deploy không nạp dữ liệu mẫu. Theo [quy trình nghiệm thu và vận hành](sample-data/operations.md) trước khi bật bộ chung hoặc bản sao. Kiểm tra release và khóa triển khai, dùng cùng thư mục Campus qua các lần nâng cấp và rollback. Chỉ cho phép ghi sau khi kiểm điều kiện trên máy đích và duyệt yêu cầu riêng. Kết quả thử local không xác nhận sức chứa EC2.

## Sơ đồ

```text
Internet ──443/80──▶ Caddy (HTTPS Let's Encrypt)
                       ├── /api/*  ──▶ api-gateway:8080 ──▶ 8 service ──▶ PostgreSQL (rikkei_jobs, mỗi service một schema)
                       └── còn lại ──▶ web:3000 (Next.js)                └─▶ mock:9000 (LMS, Meet giả lập)
```

Chỉ Caddy mở cổng ra ngoài. Postgres, các service, gateway và mock chỉ nói chuyện trong mạng Docker `rikkei-network`; actuator và `/internal/**` không đi qua Caddy.

| File | Vai trò |
|---|---|
| `compose.yaml` | Toàn bộ dịch vụ (dùng chung với máy dev) |
| `compose.prod.yaml` | Lớp phủ cho server: bỏ cổng, bắt buộc khoá riêng, thêm web và Caddy, giới hạn RAM JVM |
| `infra/deploy/Caddyfile` | Tên miền, HTTPS, định tuyến `/api` và web |
| `.env.production.example` | Mẫu biến môi trường; bản thật `.env.production` chỉ nằm trên server |
| `scripts/deploy/*.sh` | Dựng hệ thống, sao lưu, khôi phục, cài cron |

## 1. Chuẩn bị máy

- Ubuntu 22.04 hoặc 24.04, khuyến nghị 8 GB RAM. Tối thiểu 4 GB RAM kèm 4 GB swap (mục 2). Ổ đĩa 30 GB.
- Mở cổng vào: 22 (SSH), 80 và 443 (HTTP/HTTPS). Trên AWS EC2 là *Security group → Inbound rules*. Cổng 80 bắt buộc mở để Let's Encrypt cấp chứng chỉ.
- IP cố định. Trên AWS gắn *Elastic IP*, nếu không mỗi lần stop/start máy sẽ đổi IP và tên miền trỏ sai.

## 2. Cài Docker và swap

```sh
sudo apt-get update && sudo apt-get install -y ca-certificates curl git
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER"   # đăng xuất rồi SSH lại để có quyền chạy docker
docker compose version            # cần 2.24 trở lên

# Swap 4 GB (bỏ qua nếu máy có từ 8 GB RAM)
sudo fallocate -l 4G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# Giờ máy theo Việt Nam để lịch sao lưu chạy 02:30 giờ VN
sudo timedatectl set-timezone Asia/Ho_Chi_Minh
```

## 3. Tên miền

Cần một tên miền hoặc tên miền con có bản ghi A trỏ về IP server. Chọn một trong ba cách:

| Cách | Cách làm | Ghi chú |
|---|---|---|
| Tên miền của nhóm | Tạo bản ghi `A jobs.<ten-mien> → <IP>` ở nhà cung cấp DNS | Nếu dùng Cloudflare, để chế độ *DNS only* (mây xám) để Caddy tự xin chứng chỉ |
| DuckDNS (miễn phí) | Đăng nhập duckdns.org, tạo `<ten>.duckdns.org`, điền IP | Có trang quản lý, đổi IP dễ |
| sslip.io (không cần đăng ký) | Dùng thẳng `52-64-228-226.sslip.io` (IP viết bằng gạch ngang) | Tự trỏ về IP đó; Let's Encrypt cấp được nhưng có thể bị giới hạn số lượt chung |

Kiểm tra: `nslookup <tên-miền>` phải ra đúng IP server trước khi sang mục 6.

## 4. Lấy mã nguồn

```sh
sudo mkdir -p /opt/rikkei-jobs && sudo chown "$USER" /opt/rikkei-jobs
git clone https://github.com/Rikkei-JOB/Rikkei-Jobs.git /opt/rikkei-jobs
cd /opt/rikkei-jobs
git checkout test        # nhánh đã gộp các module
```

Repo riêng tư thì clone bằng *deploy key* chỉ đọc (GitHub → Settings → Deploy keys) hoặc token có hạn; không lưu mật khẩu GitHub trên server.

## 5. Biến môi trường

```sh
cp .env.production.example .env.production
chmod 600 .env.production
openssl rand -base64 48   # chạy 4 lần, dán vào POSTGRES_PASSWORD, JWT_SECRET, INTERNAL_SERVICE_KEY, LMS_SERVICE_KEY
nano .env.production      # điền DOMAIN, ACME_EMAIL, 4 khoá trên, kênh cảnh báo (mục 9)
```

- `.env.production` bị `.gitignore` chặn (`.env.*`). Không commit, không gửi qua chat; ai cần thì vào server đọc.
- Thiếu khoá bắt buộc thì `docker compose` dừng ngay và báo tên biến. Service còn tự từ chối khởi động nếu khoá trùng giá trị mặc định trong repo (`APP_SECURITY_REQUIRE_STRONG_SECRETS=true`, lớp `StrongSecretsCheck`).
- **Ảnh giới thiệu (company-service, DN-01/DN-02):** bốn biến Cloudinary đặt trong `.env.production`; `compose.yaml` truyền chúng vào `company-service`:
  - `CLOUDINARY_CLOUD_NAME`: tên cloud của tài khoản Cloudinary của nhóm.
  - `CLOUDINARY_API_KEY`: API key của tài khoản đó.
  - `CLOUDINARY_API_SECRET`: API secret, **chỉ đặt ở backend** (dùng để ký upload). Không đặt vào `NEXT_PUBLIC_*` hay bất kỳ biến nào của web, không ghi vào log.
  - `CLOUDINARY_UPLOAD_FOLDER`: thư mục lưu ảnh trên Cloudinary, mặc định `rikkei-jobs/intro`.
  - API key phải có quyền tạo tài nguyên (upload). Thiếu quyền, Cloudinary trả 403 `missing permissions (actions=["create"])` khi upload; thêm quyền cho API key trong Cloudinary rồi thử lại.
  - Để trống các biến này thì endpoint ký `POST /companies/images/sign` trả 503 `IMAGE_UPLOAD_NOT_CONFIGURED`, còn service vẫn chạy bình thường. Sau khi sửa `.env.production`, chạy lại `sh scripts/deploy/deploy.sh`.
- `AI_KEY_ENCRYPTION_KEY` (cần khi dùng AI thật): tạo bằng `openssl rand -base64 32`, sau đó nhập API key ở Quản trị → Cấu hình AI. Các biến `AI_API_KEY`, `AI_*_API_KEY` cũ không còn tác dụng. Đổi hoặc mất khoá này thì phải nhập lại API key.
- Đổi `POSTGRES_PASSWORD` **sau** khi DB đã được tạo thì phải đổi cả trong Postgres (`ALTER USER postgres PASSWORD '...'`), vì mật khẩu chỉ được đặt ở lần khởi tạo volume đầu tiên.

## 6. Dựng hệ thống

```sh
sh scripts/deploy/deploy.sh
```

Script kiểm cấu hình, build lần lượt từng image (lần đầu khoảng 20–40 phút, Maven và npm tải thư viện), rồi chạy tất cả và chờ healthcheck xanh. Caddy xin chứng chỉ trong vòng một phút sau khi chạy.

Dữ liệu mẫu:
- Tài khoản mẫu tự tạo khi chạy profile `dev` (mặc định của bản demo): HR `hr1@rikkeijobs.test` / `Test@123`; ứng viên, mentor, cán bộ, quản trị đăng nhập ở tab "Qua LMS" (`lms-sv-001`, `lms-mt-001`, `lms-st-001`, `lms-ad-001`).
- 1.000 hồ sơ và 50 JD của NT-16 (tuỳ chọn, chạy sau khi các service đã lên):

```sh
docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/seed.sql
```

## 7. Kiểm tra sau khi dựng

| Kiểm | Cách làm | Kết quả đúng |
|---|---|---|
| HTTPS | Mở `https://<tên-miền>` | Trang chủ, ổ khoá hợp lệ; `http://` tự chuyển sang `https://` |
| Đăng nhập | `hr1@rikkeijobs.test` / `Test@123` | Vào trang HR |
| Swagger | `https://<tên-miền>/api/docs` | Đủ 8 service |
| Trang 404 | Mở `https://<tên-miền>/khong-ton-tai` | Trang "Không tìm thấy trang" |
| Cổng đóng | Từ máy khác: `nc -zv <IP> 5432` và `nc -zv <IP> 8080` | Không kết nối được |
| Trạng thái | `docker compose -f compose.yaml -f compose.prod.yaml --env-file .env.production ps` | Mọi dịch vụ `healthy` hoặc `running` |

Sau đó cài sao lưu (mục 8) và thử cảnh báo (mục 9).

## 8. Sao lưu và khôi phục DB

### Sao lưu hằng ngày

```sh
sh scripts/deploy/backup-db.sh       # chạy thử một lần ngay
sh scripts/deploy/install-cron.sh    # cài cron 02:30 mỗi ngày
crontab -l                           # thấy dòng "# rikkei-jobs-backup"
ls -lh /var/backups/rikkei-jobs      # các file rikkei_jobs-YYYYMMDD-HHMMSS.dump
```

- `backup-db.sh` chạy `pg_dump -Fc` (toàn bộ schema, đã nén) trong container Postgres, kiểm file đọc được bằng `pg_restore --list`, rồi mới đổi tên thành `.dump`; file hỏng bị xoá và script trả lỗi.
- Giữ 7 bản mới nhất (`BACKUP_KEEP`), bản cũ hơn tự xoá. Nhật ký ở `~/rikkei-backup.log`.
- Thư mục sao lưu chỉ chủ sở hữu đọc được (`chmod 700`), vì file chứa toàn bộ dữ liệu cá nhân.
- Thư mục `/var/backups/rikkei-jobs` phải ghi được: `sudo mkdir -p /var/backups/rikkei-jobs && sudo chown "$USER" /var/backups/rikkei-jobs`.
- Sao lưu nằm trên cùng máy, nên mất máy là mất cả bản sao lưu. Nên chép định kỳ ra ngoài, ví dụ `scp` về máy nhóm hoặc S3.

### Thử khôi phục vào DB trống

```sh
sh scripts/deploy/restore-db.sh "$(ls -1t /var/backups/rikkei-jobs/*.dump | head -1)"
```

Script tạo DB mới `rikkei_jobs_restore` (đặt tên khác bằng tham số thứ hai), khôi phục vào đó với `--exit-on-error`, rồi in số dòng của các bảng chính và danh sách schema để so với DB thật:

```sh
docker exec rikkei-postgres psql -U postgres -d rikkei_jobs -tAc \
  "SELECT (SELECT count(*) FROM public.users), (SELECT count(*) FROM profile.candidate_profiles), (SELECT count(*) FROM company.jobs)"
```

Script không bao giờ ghi đè DB đã tồn tại. Thử xong thì xoá: `docker exec rikkei-postgres dropdb -U postgres rikkei_jobs_restore`.

Kết quả chạy thử trên máy dev ngày 04/12/2026 (bản sao 3,5 MB, khôi phục trong 9 giây):

```text
Tạo DB trống rikkei_jobs_restore
Khôi phục .../rikkei_jobs-20261204-110601.dump vào rikkei_jobs_restore
Xong. Số dòng một số bảng chính:
  public.users                     1009
  profile.candidate_profiles       1001
  company.jobs                     70
  recruitment.applications         3
```

Số dòng khớp DB gốc (1009 / 1001 / 70), đủ 7 schema: ai, assessment, company, learning, profile, public, recruitment.

### Khôi phục khi mất dữ liệu thật

Chỉ làm khi DB thật đã hỏng; dữ liệu phát sinh sau bản sao lưu sẽ mất.

```sh
COMPOSE="docker compose -f compose.yaml -f compose.prod.yaml --env-file .env.production"
sh scripts/deploy/backup-db.sh                                      # giữ lại hiện trạng nếu DB còn đọc được
$COMPOSE stop caddy web api-gateway identity-service profile-service company-service \
  recruitment-service learning-service internship-service assessment-service ai-service
docker exec rikkei-postgres dropdb -U postgres rikkei_jobs
sh scripts/deploy/restore-db.sh /var/backups/rikkei-jobs/<file>.dump rikkei_jobs
$COMPOSE up -d --wait
```

## 9. Cảnh báo lỗi 5xx

Mọi response 5xx của 8 service (bộ lọc `AlertServletFilter`) và lỗi gateway khi service phía sau không trả lời (`GatewayAlertFilter`) đều gửi tin về kênh nhóm, gồm service, method, đường dẫn, thời điểm (giờ VN), tên lỗi và trace id. Cùng một lỗi trong 60 giây chỉ gửi một tin; các lần sau được đếm và ghi vào tin kế tiếp.

Cấu hình trong `.env.production` (một hoặc cả hai):

- **Discord:** kênh → *Edit Channel → Integrations → Webhooks → New Webhook → Copy Webhook URL*, dán vào `ALERT_DISCORD_WEBHOOK_URL`.
- **Telegram:** tạo bot với @BotFather lấy token, thêm bot vào nhóm, gửi một tin trong nhóm, mở `https://api.telegram.org/bot<TOKEN>/getUpdates` lấy `chat.id` (số âm). Điền `ALERT_TELEGRAM_BOT_TOKEN` và `ALERT_TELEGRAM_CHAT_ID`.

Sau khi sửa `.env.production`, chạy lại `sh scripts/deploy/deploy.sh` (không đổi code thì chỉ khởi động lại).

Thử bằng lỗi 500 có chủ đích (chỉ ADMIN gọi được):

```sh
D=https://<tên-miền>/api/v1
TICKET=$(curl -s -X POST $D/auth/dev/sso-ticket -H 'Content-Type: application/json' -d '{"lmsUserId":"lms-ad-001"}' | sed 's/.*"ticket":"\([^"]*\)".*/\1/')
TOKEN=$(curl -s -X POST $D/auth/sso -H 'Content-Type: application/json' -d "{\"ticket\":\"$TICKET\"}" | sed 's/.*"accessToken":"\([^"]*\)".*/\1/')
curl -i -X POST $D/admin/ops/alert-test -H "Authorization: Bearer $TOKEN"   # HTTP 500, kênh nhóm nhận tin trong vài giây
```

Không nhận được tin: xem `docker logs infra-identity-service-1 2>&1 | grep -i "cảnh báo"`. Log ghi lý do (sai URL, kênh từ chối) nhưng không bao giờ in URL webhook hay token.

## 10. Nhật ký thao tác (audit_logs)

Mọi request POST/PUT/PATCH/DELETE của 8 service được middleware chung (`AuditLogFilter` trong common-core) ghi vào bảng `audit.audit_logs(id, user_id, action, entity, entity_id, data jsonb, ip, created_at)`. Service khởi động trước tự tạo bảng.

- `action`: method và mẫu route, ví dụ `PATCH /admin/users/{id}/lock`. `entity`, `entity_id`: suy ra từ route (khi tạo mới thì lấy `id` trong response).
- `data`: service, mã trả về, đường dẫn, query (đã che token/mật khẩu), biến đường dẫn, vai trò, thời gian xử lý. **Không** lưu body request/response vì có thể chứa mật khẩu, email, số điện thoại.
- `ip`: IP thật của người dùng (X-Forwarded-For do Caddy đặt).
- Bỏ qua `/internal/**` (service gọi nhau) và request bị từ chối ngay ở bước xác thực (token sai → 401).
- Các bảng nhật ký riêng có từ trước (`ai_logs`, `change_logs`, `contact_access_logs`, `application_status_history`) giữ nguyên.

Xem: quản trị gọi `GET /api/v1/admin/audit-logs?method=DELETE&from=2026-12-10` (lọc `userId`, `method`, `entity`, `entityId`, `from`, `to`), hoặc truy vấn thẳng:

```sh
docker exec rikkei-postgres psql -U postgres -d rikkei_jobs -c \
  "SELECT created_at, user_id, action, entity, entity_id, ip FROM audit.audit_logs ORDER BY id DESC LIMIT 20"
```

Tắt (không khuyến nghị): `APP_AUDIT_ENABLED=false`.

## 11. Cập nhật phiên bản mới

```sh
cd /opt/rikkei-jobs
sh scripts/deploy/backup-db.sh          # sao lưu trước khi cập nhật
sh scripts/deploy/deploy.sh --pull      # git pull, build lại, khởi động lại những gì thay đổi
```

Flyway của từng service tự chạy migration mới khi khởi động.

## 12. Kiểm tra repo không chứa secret

```sh
git ls-files | grep -E '(^|/)\.env($|\.)' | grep -v example           # phải rỗng
git ls-files | grep -E '\.(pem|key)$'                                   # phải rỗng
git log -p -20 | grep -nE 'BEGIN (RSA|OPENSSH) PRIVATE KEY|discord(app)?\.com/api/webhooks/|[0-9]{8,10}:AA[0-9A-Za-z_-]{30,}'   # phải rỗng
```

Các giá trị như `dev-internal-key` hay khoá JWT mặc định trong `application.yml`/`compose.yaml` là khoá dev công khai, chỉ để chạy máy cá nhân; server thật không chạy được với chúng (mục 5).

## 13. Sự cố thường gặp

| Hiện tượng | Nguyên nhân thường gặp | Cách xử lý |
|---|---|---|
| Trình duyệt báo chứng chỉ không hợp lệ | DNS chưa trỏ đúng IP, hoặc cổng 80 bị chặn | `nslookup <tên-miền>`; mở cổng 80; `docker logs infra-caddy-1` |
| Service khởi động lại liên tục | Thiếu RAM | `free -h`, `docker stats`; thêm swap hoặc giảm `-Xmx` trong `JAVA_TOOL_OPTIONS` |
| Service báo `APP_SECURITY_REQUIRE_STRONG_SECRETS=true nhưng...` | Khoá còn trống hoặc trùng giá trị mặc định | Đặt khoá ngẫu nhiên trong `.env.production` (mục 5) |
| Đăng nhập báo lỗi kết nối | Gateway chưa `healthy` | `docker compose ... ps`, `docker logs infra-api-gateway-1` |
| Web hiện "Mất kết nối tới máy chủ" | Gateway hoặc service sập (502/504) | Kênh cảnh báo đã có tin; xem log service tương ứng |
| Đổi tên miền nhưng web vẫn gọi tên cũ | `NEXT_PUBLIC_API_URL` được nhúng lúc build | Chạy lại `deploy.sh` để build lại image web |
