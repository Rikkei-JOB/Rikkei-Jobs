# Quy trình triển khai Rikkei Jobs

Bản hướng dẫn cho [Rikkei Jobs trên EC2](https://rikkei-jobs.duckdns.org/) ngày 22/12/2026. Thư mục chạy Docker Compose và thư mục chứa mã nguồn để build là hai thư mục riêng.

## 1. Kiểm tra mã nguồn

- Tạo PR vào `test`. Ghi rõ commit, dịch vụ thay đổi, migration, cấu hình cần bổ sung và kết quả kiểm thử. Chờ review và kiểm tra GitHub Actions.
- [CI](../.github/workflows/ci.yml) chạy khi push hoặc mở PR vào `test` và `main`. Các bước chính gồm test mock, Maven, kiểm tra kiểu, lint, build, Playwright và kiểm thử script deploy. Push lên `main` qua đủ CI sẽ build và push image lên GHCR. Sau khi bật CD, cùng workflow sẽ cập nhật EC2. Các bước triển khai thủ công bên dưới dùng khi cần xử lý sự cố hoặc trong giai đoạn chuẩn bị CD.
- Dùng Java 21, Maven và Node.js 24. Chạy các lệnh sau từ thư mục gốc trong Bash với môi trường kiểm thử riêng. Xem biến môi trường và dịch vụ phụ thuộc trong workflow.

```bash
(cd mock && npm ci && npm test)
(cd server && mvn clean test)
(cd web && npm ci && npm run type-check && npm run lint && npm run build &&
 npx playwright install chromium && npm run test:e2e)
```

## 2. Bật CD trên GitHub và EC2

Chuỗi tự động là `push main → CI → publish-images → deploy-ec2`. Job publish tạo artifact `ec2-release-<attempt>` chứa `release.json` và ghi release ID vào Actions summary. Các image mang tag theo commit và build attempt. EC2 lấy image bằng digest trong artifact. Nếu matrix build lỗi hoặc bị rerun từng phần, chọn **Re-run all jobs** để tạo lại đầy đủ các digest trong cùng attempt.

### Cấu hình GitHub

1. Đưa workflow đã review lên `main` và cấu hình bảo vệ nhánh `main`. Tạo repository variable `CD_IMAGE_PLATFORM` bằng `linux/amd64` hoặc `linux/arm64` theo `uname -m` trên EC2.
2. Tạo environment `production-ec2`, giới hạn nhánh phát hành là `main`. Đặt environment variables `EC2_HOST`, `EC2_USER` và secrets `EC2_SSH_PRIVATE_KEY`, `EC2_SSH_KNOWN_HOSTS`. Ghi host key đã xác minh của đúng EC2. Runner cần có đường SSH được phép đến máy. Với luồng tự động, cấu hình environment để cho phép triển khai từ `main` sau khi job publish thành công.
3. Đặt `CD_EC2_ENABLED=false` để chạy `preflight` sau khi publish trên `main`. Runner tải đúng artifact theo ID, đối chiếu manifest với commit và lần build, rồi gọi `status` qua SSH để kiểm tra baseline của 11 service và trạng thái triển khai. Kiểm tra quyền pull từng digest trên EC2 riêng. Nếu bỏ trống biến, cả hai job `preflight` và `deploy-ec2` đều được bỏ qua.

### Chuẩn bị EC2

1. Đối chiếu Dockerfile, kiến trúc, build args production, Compose project, tên các service và cấu hình Nginx với runtime hiện tại. Đưa các thay đổi Dockerfile cần thiết lên repo trước khi phát hành bản đầu. Cài Bash, jq, flock, curl và Docker Compose hỗ trợ `up --wait`. Tài khoản chạy Docker trên host đăng nhập GHCR bằng PAT classic có `read:packages` và quyền đọc 11 package.
2. Cài `scripts/deploy/ec2-release.sh`, `ec2-release-ssh.sh`, `release-manifest.sh` và `release-services.json` vào `/opt/rikkei-release/`. Đặt thư mục và các file thuộc root. Cấp quyền chạy cho hai file `ec2-release*.sh`. Dùng khóa SSH riêng của automation với tùy chọn `restrict,command="/opt/rikkei-release/ec2-release-ssh.sh"`. Tài khoản SSH này chỉ có sudo không mật khẩu cho hai lệnh chính xác `/opt/rikkei-release/ec2-release.sh status` và `/opt/rikkei-release/ec2-release.sh apply`. Việc ghi baseline và rollback thực hiện bằng tài khoản vận hành.
3. Tạo `/etc/rikkei-jobs/release.conf` thuộc root với quyền `0600`. Điền giá trị đã xác minh trên host. Ví dụ dưới đây dùng đường dẫn trong bản runbook và tên project `rikkei`.

```bash
RUNTIME_DIR=/home/ubuntu/rikkei/releases/nt08-20261220
COMPOSE_PROJECT=rikkei
COMPOSE_FILES=(compose.yaml compose.override.yaml)
# COMPOSE_ENV_FILE=.env.production  # Chỉ đặt nếu runtime hiện dùng file env riêng
STATE_DIR=/var/lib/rikkei-release
PUBLIC_URL=https://rikkei-jobs.duckdns.org
POSTGRES_SERVICE=postgres
NGINX_SERVICE=nginx
MIN_FREE_MIB=2048
```

4. Nếu host đã có luồng deploy cũ, thực hiện bước chuyển giao bên dưới trước khi ghi baseline. Chạy `sudo /opt/rikkei-release/ec2-release.sh baseline [SHA]` trước lần deploy đầu. Chỉ truyền SHA khi biết chính xác bản đang chạy và bản đó nằm trong lịch sử `main`. Nếu bỏ SHA, đợt deploy đầu sẽ sao lưu DB dù chưa xác định được thay đổi migration. Lệnh baseline gắn tag cục bộ cho image hiện tại. Lệnh `sudo /opt/rikkei-release/ec2-release.sh status` xác nhận baseline.
5. Chờ `preflight` xanh, đối chiếu digest, diễn tập restore và rollback trên dữ liệu tách biệt. Hoàn thành chuyển giao Campus bên dưới và giám sát lần phát hành đầu. Chỉ bật `CD_EC2_ENABLED=true` sau khi nghiệm thu. Lần push kế tiếp lên `main` sẽ deploy. Kiểm tra Actions summary, số container tạo lại và bốn smoke check HTTPS.

### Chuyển ghi danh Campus từ mock lưu trong bộ nhớ

1. Cài thêm `scripts/deploy/campus-enrollments.js` vào `/opt/rikkei-release/` với chủ sở hữu root, mode `0644`. Dùng phiên bản `ec2-release.sh` cùng commit. Lấy ID image cũ bằng `sudo jq -r .image_ids.mock /var/lib/rikkei-release/current.json` khi baseline còn là bản gốc.
2. Trong `release.conf`, đặt `LMS_LEGACY_IMAGE_ID` bằng ID đầy đủ vừa lấy, đặt `LMS_STATE_DIR=/var/lib/rikkei-release/campus`. Thư mục này dành riêng cho UID/GID 1000 của mock. Overlay của CD sẽ mount vào `/campus` và đặt `LMS_STATE_FILE=/campus/enrollments.json`. Khi vận hành thủ công sau chuyển giao, luôn nạp thêm `-f compose.release.yaml` sau hai file Compose gốc.
3. Chạy `sudo /opt/rikkei-release/ec2-release.sh stage-campus` bằng tài khoản vận hành. Lệnh đọc API nội bộ, đối chiếu điểm, lưu bản sao trong thư mục backups và chuẩn bị file dữ liệu. Trước lần thay mock đầu, tạm dừng ghi danh và chấm điểm, chạy lại lệnh này rồi giữ ngừng ghi đến khi xác nhận số lượt và điểm trên mock mới. Nếu dữ liệu thay đổi sau lúc chụp, script dừng để người vận hành chụp lại. Nếu số bản ghi giảm, đối chiếu với bản sao trước khi tiếp tục.
4. Khi cần rollback về image lưu trong bộ nhớ, giữ ngừng ghi trong suốt quá trình. Script nạp lại ghi danh, tiến độ, điểm và trạng thái qua API cũ. API cũ cấp lại thời điểm ghi danh. Bản sao trong backups giữ thời điểm gốc. Kiểm tra lại dữ liệu trước khi mở ghi.

### Chuyển giao trên EC2 hiện tại

- Đặt `CD_IMAGE_PLATFORM=linux/amd64` cho host `x86_64`. Dùng project `rikkei` và hai file Compose trong `/home/ubuntu/rikkei/releases/nt08-20261220` ở ví dụ trên. Đã xác nhận bộ file này khai báo đủ 11 service phát hành và `docker compose ps` tìm được container Postgres đang healthy. Nhãn Compose của Postgres, RabbitMQ và Redis trỏ đến `releases/8a28568`, nên dùng nhãn trên từng container khi đối chiếu nguồn của service.
- Host đã có `$HOME/rikkei/cd/ec2.py` và `$HOME/rikkei/deploy.lock`. Kiểm tra các job định kỳ hoặc luồng thủ công gọi script cũ, tạm dừng các nguồn kích hoạt đó và chờ lượt deploy đang chạy hoàn tất. Script mới dùng khóa `$STATE_DIR/deploy.lock` riêng. Có thể kiểm tra khóa cũ từ tài khoản `ubuntu` bằng `flock -n "$HOME/rikkei/deploy.lock" true`. Lệnh chỉ xác nhận khóa trống tại thời điểm kiểm tra.
- Ghi baseline từ 11 container đang chạy bằng lệnh trên. Chỉ truyền SHA nếu đã đối chiếu được cùng một commit cho cả bản đang chạy. Tên thư mục `8a28568` chỉ xuất hiện trên nhãn của các container hạ tầng, nên ghi baseline không truyền SHA nếu chưa có bằng chứng khác. Dùng runbook xử lý lỗi hoặc rollback của CD khi cần khôi phục sau chuyển giao.

### Phát hành lần đầu có giám sát

Giữ `CD_EC2_ENABLED=false`. Khi đã duyệt bản phát hành, lấy `release.json` từ artifact của lần chạy `main` có `preflight` xanh. Đối chiếu SHA, run ID, attempt và digest của 11 image với bản vừa duyệt. Chạy trên EC2 trong thư mục chứa manifest sau khi đã tạm dừng ghi danh và chấm điểm. Lệnh `apply` sẽ thay container thật.

```bash
(
  set -euo pipefail
  runner=/opt/rikkei-release/ec2-release.sh
  sudo bash /opt/rikkei-release/release-manifest.sh validate /dev/stdin < release.json
  sudo "$runner" stage-campus
  sudo "$runner" status |
    jq -e --slurpfile release release.json '
      select(.phase == null and (.baseline.release_id | startswith("baseline-")))
      | {expected_baseline: .baseline, release: $release[0], migration_backup_required: true}
    ' | sudo "$runner" apply
  sudo "$runner" status
)
```

Xác nhận `phase=complete`, đúng release ID, kiểm tra đăng nhập LMS và Google, dữ liệu điểm, API việc làm và các smoke check trước khi mở lại thao tác ghi. Nếu dừng giữa chừng, dùng cùng artifact và baseline đã ghi để tiếp tục theo journal hoặc rollback.

### Xử lý deploy lỗi

- Dùng `status` và journal `$STATE_DIR/deployment.json` để xác định bản đích và service đã chạm tới. Khi deploy dở, GitHub Actions có thể rerun job deploy của đúng bản đã publish. Nếu artifact đã hết hạn hoặc cần bỏ bản dở, xử lý rollback trên EC2 trước khi nhận bản mới.
- Khi đã kiểm tra schema tương thích, chạy `sudo /opt/rikkei-release/ec2-release.sh rollback --schema-compatible`. Lệnh dùng image cục bộ đã giữ và chạy lại smoke checks. Với migration chưa xác minh tương thích, thực hiện quy trình khôi phục bên dưới. Không xóa image đang giữ cho bản hiện tại và bản ngay trước đó.
- Khi thay image hoặc override thủ công, tạm dừng CD và xử lý trạng thái dưới cùng khóa `$STATE_DIR/deploy.lock`. CD kiểm tra image đang chạy với baseline. Nếu có chênh lệch, đối chiếu lại trạng thái trước khi cho workflow chạy tiếp.

## 3. Chuẩn bị bản phát hành thủ công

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

## 4. Sao lưu trước khi cập nhật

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

## 5. Cập nhật và kiểm tra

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

## 6. Khôi phục khi có lỗi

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

Kiểm tra lại các bước cập nhật và kiểm tra ở trên. Đổi image không tự hoàn tác migration. Nếu cần phục hồi dữ liệu, dừng ghi, sao lưu hiện trạng, thử phục hồi vào cơ sở dữ liệu mới và đối chiếu các thay đổi sau thời điểm sao lưu trước khi chuyển kết nối. Không xóa volume.

## Liên hệ với Sprint 6

NT-09 chuẩn bị [phương án triển khai](../scripts/deploy/deploy.sh) dùng Caddy, `compose.prod.yaml` và `.env.production`, kèm [sao lưu](../scripts/deploy/backup-db.sh) và [khôi phục](../scripts/deploy/restore-db.sh). Máy EC2 đang dùng Nginx với cấu hình riêng. Không chạy chồng hai phương án trên cùng máy. Lịch sao lưu của phương án Caddy cần được kiểm tra riêng nếu áp dụng trên EC2.
