# Quy trình triển khai Rikkei Jobs

> EC2 hiện tại tự triển khai sau khi merge vào `test` và CI đạt. Xem [CI/CD cho web, backend và Campus LMS](cd-github-actions.md) trước khi thao tác thủ công.

Bản hướng dẫn cho [Rikkei Jobs trên EC2](https://rikkei-jobs.duckdns.org/) ngày 22/12/2026. Thư mục chạy Docker Compose và thư mục chứa mã nguồn để build là hai thư mục riêng.

## 1. Kiểm tra mã nguồn

- Tạo PR vào `test`. Ghi rõ commit, dịch vụ thay đổi, migration, cấu hình cần bổ sung và kết quả kiểm thử. Chờ review và kiểm tra GitHub Actions.
- [CI](../.github/workflows/ci.yml) chạy khi push hoặc mở PR vào `test` và `main`. Các bước chính gồm test mock, Maven, kiểm tra kiểu, lint, build và Playwright. Việc đưa image lên EC2 hiện là bước thủ công. Merge PR không tự cập nhật máy chủ.
- Dùng Java 21, Maven và Node.js 24. Chạy các lệnh sau từ thư mục gốc trong Bash với môi trường kiểm thử riêng. Xem biến môi trường và dịch vụ phụ thuộc trong workflow.

```bash
(cd mock && npm ci && npm test)
(cd server && mvn clean test)
(cd web && npm ci && npm run type-check && npm run lint && npm run build &&
 npx playwright install chromium && npm run test:e2e)
```

## 2. Chuẩn bị bản phát hành

Kết nối bằng tài khoản vận hành và khóa SSH cá nhân trong PowerShell. Đặt biến `EC2_HOST` bằng tên hoặc IP máy chủ nhóm đã xác nhận. Không chép khóa vào repo.

```powershell
ssh -o IdentitiesOnly=yes -i "$env:USERPROFILE\Downloads\key.pem" "ubuntu@$env:EC2_HOST"
```

Trên EC2, xác nhận đúng project Docker Compose và dung lượng còn trống. Thư mục vận hành có `compose.yaml`, `compose.override.yaml`, cấu hình môi trường riêng và `https.conf`. Giữ nguyên các tệp này khi chuyển mã nguồn.

```bash
set -euo pipefail
umask 077
runtime="$HOME/rikkei/releases/nt08-20261220"
cd "$runtime"
sudo docker compose config --quiet
sudo docker compose ps
sudo docker compose config --images
df -h .
```

Tạo thư mục nguồn mới cho từng lần phát hành. Dùng mã đã kiểm thử, giữ cả hai Dockerfile dành cho EC2 và các tùy chỉnh máy chủ đã đối chiếu. Không đóng gói khóa, dữ liệu thật, thư mục build hoặc tệp môi trường vào image. Ghi lại commit và các khác biệt của bản build. Đối chiếu [cấu hình LMS và Google](lms-google-production.md) nếu thay đổi đăng nhập.

Ví dụ dưới đây dành cho bộ Dockerfile trong thư mục nguồn `hr-registration-20261222` trên EC2. Dockerfile backend của bản này chỉ đóng gói identity và company. Kiểm tra lại danh sách Maven khi đổi dịch vụ. Đặt `SOURCE_DIR` và `RELEASE_TAG` cho bản **mới**, không dùng lại tag đang chạy.

```bash
cd "${SOURCE_DIR:?Thiếu thư mục nguồn riêng}"
tag="${RELEASE_TAG:?Thiếu tag phát hành}"
for svc in identity-service company-service; do
  sudo docker build -f server/Dockerfile.deploy --build-arg "MODULE=services/$svc" \
    -t "rikkei-$svc:$tag" server
done
sudo docker build -f web/Dockerfile.deploy -t "rikkei-web:$tag" web
```

## 3. Sao lưu trước khi cập nhật

```bash
cd "$runtime"
backup="$HOME/rikkei/backups/pre-$tag-$(date -u +%Y%m%d%H%M%S)"
mkdir -m 700 "$backup"
cp -p compose.override.yaml https.conf "$backup/"
sudo docker compose config --images > "$backup/images.txt"
sudo docker exec rikkei-postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$backup/before.dump"
sudo docker exec -i rikkei-postgres pg_restore -l < "$backup/before.dump" > /dev/null
```

Dừng nếu sao lưu lỗi. Lệnh cuối chỉ kiểm tra khả năng đọc danh mục bản sao. Để nghiệm thu khôi phục, cần thử trên PostgreSQL tách biệt rồi đối chiếu dữ liệu. Hạn chế quyền đọc thư mục sao lưu vì cấu hình chứa dữ liệu nhạy cảm.

## 4. Cập nhật và kiểm tra

Chỉ thay tag image của các dịch vụ vừa build trong `compose.override.yaml`. Giữ các biến môi trường hiện có. Nếu cần đổi Nginx, cập nhật nội dung `https.conf` tại chỗ để giữ liên kết tệp giữa máy chủ và container. Có thể gián đoạn ngắn trong lúc tạo lại container. Flyway chạy khi dịch vụ Spring Boot khởi động. Không chỉnh tay bảng dữ liệu.

```bash
cd "$runtime"
sudo docker compose config --quiet
sudo docker compose config --images
sudo docker exec rikkei-nginx-1 nginx -t
sudo docker exec rikkei-nginx-1 nginx -s reload
for svc in identity-service company-service web; do
  sudo docker compose up -d --no-deps --no-build --wait --wait-timeout 270 "$svc"
done
sudo docker compose ps
base=https://rikkei-jobs.duckdns.org
for url in '/login?tab=hr' /api/v1/public/jobs /lms-demo/session /api/v1/auth/google/config; do
  curl -fsS --max-time 20 -o /dev/null -w "$url %{http_code}\n" "$base$url"
done
```

- Kiểm tra các URL trên trả 200, kết nối HTTPS hợp lệ và bản ghi migration mới nhất thành công. Kiểm tra log riêng từng dịch vụ khi có lỗi, che thông tin nhạy cảm trước khi chia sẻ.
- Khách truy cập `/api/v1/auth/hr-requests` và `/api/v1/companies/hr-onboarding` phải nhận 401 hoặc 403. Gửi JSON rỗng đến `POST /api/v1/auth/register-hr` phải nhận 400.
- Kiểm tra giao diện trên điện thoại và máy tính. Trên môi trường thử nghiệm, dùng tài khoản mẫu để kiểm tra chờ duyệt, từ chối, duyệt và đăng nhập lại. Không tạo dữ liệu giả trên production.
- Lưu tag, kết quả kiểm tra, thời điểm triển khai và vị trí bản sao trong nhật ký vận hành.

### Xử lý lỗi 500 sau khi đổi container

Nếu các dịch vụ đã healthy nhưng API vẫn báo 500, so sánh IP trong lỗi `Connection refused` của Gateway với IP hiện tại. Gateway có thể vẫn kết nối tới địa chỉ cũ khi nhiều container được tạo lại cùng lúc. Ưu tiên cập nhật lần lượt từng dịch vụ. Khi đã xác nhận IP cũ, làm mới Gateway rồi kiểm tra lại toàn bộ URL ở trên.

```bash
sudo docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$(sudo docker compose ps -q identity-service)"
sudo docker compose restart --no-deps api-gateway
sudo docker compose up -d --no-build --no-recreate --no-deps --wait --wait-timeout 180 api-gateway
```

## 5. Khôi phục khi có lỗi

Kiểm tra bản cũ có tương thích với schema sau migration và vẫn bảo đảm quyền truy cập. Nếu không tương thích, tạm khóa luồng bị ảnh hưởng và sửa tiến thay vì mở quyền ngoài ý muốn. Khi an toàn, dùng đúng thư mục backup của lần triển khai vừa thực hiện.

```bash
cd "$runtime"
cp -p "$backup/compose.override.yaml" compose.override.yaml
cat "$backup/https.conf" > https.conf
sudo docker compose config --quiet
sudo docker exec rikkei-nginx-1 nginx -t
sudo docker exec rikkei-nginx-1 nginx -s reload
for svc in identity-service company-service web; do
  sudo docker compose up -d --no-deps --no-build --wait --wait-timeout 270 "$svc"
done
```

Kiểm tra lại các bước ở mục 4. Đổi image không tự hoàn tác migration. Nếu cần phục hồi dữ liệu, dừng ghi, sao lưu hiện trạng, thử phục hồi vào cơ sở dữ liệu mới và đối chiếu các thay đổi sau thời điểm sao lưu trước khi chuyển kết nối. Không xóa volume.

## Liên hệ với Sprint 6

NT-09 chuẩn bị [phương án triển khai](../scripts/deploy/deploy.sh) dùng Caddy, `compose.prod.yaml` và `.env.production`, kèm [sao lưu](../scripts/deploy/backup-db.sh) và [khôi phục](../scripts/deploy/restore-db.sh). Máy EC2 đang dùng Nginx với cấu hình riêng. Không chạy chồng hai phương án trên cùng máy. Lịch sao lưu của phương án Caddy cần được kiểm tra riêng nếu áp dụng trên EC2.
