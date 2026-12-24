# GitHub Actions, GHCR và EC2 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal** Tự phát hành từ push lên `main` sau khi CI xanh, dùng Buildx cache theo service và deploy đúng bộ image đã push lên GHCR.

**Architecture** `ci.yml` gọi hai reusable workflows theo thứ tự publish và deploy. Publish sinh manifest chứa digest cho 11 service. Deploy gửi manifest qua SSH để script trên EC2 cập nhật Docker Compose và kiểm tra Nginx.

**Tech Stack** GitHub Actions, Docker Buildx/BuildKit, GHCR, Bash, jq, OpenSSH, Docker Compose, Nginx và PostgreSQL.

**Spec** [Thiết kế CD cho GitHub Actions, GHCR và EC2](../specs/2026-12-23-github-actions-ghcr-ec2-cd-design.md).

## Global Constraints

- Chỉ sự kiện `push` vào `refs/heads/main` qua đủ `mock-contracts`, `backend-build`, `frontend-build` và job mới `cd-contracts` được publish. Giữ CI trên PR và `test`. Repo hiện dùng `test` làm nhánh mặc định, nên quy trình phát hành cần đưa workflow đã review lên `main`.
- Build đủ 11 service tại cùng SHA. Cache dùng một scope ổn định cho mỗi service. Deploy dùng digest của registry và manifest từ job publish thành công.
- GitHub Environment `production-ec2` giới hạn `main`. Deploy chỉ chạy khi `CD_EC2_ENABLED=true`. Cấp `packages: write` cho bước publish. Cấp quyền đọc repo và artifact cần thiết cho deploy. Tệp môi trường production, GHCR pull credential và cấu hình Nginx thuộc máy EC2.
- Giữ nguyên project Compose, Postgres, proxy, volume và đường dẫn vận hành hiện tại. Backup trước khi áp dụng migration hoặc khi chưa xác minh được baseline. Khôi phục dữ liệu đi theo runbook PostgreSQL.
- Các lệnh test Bash dưới đây chạy trên Linux hoặc WSL với Bash, jq và Docker tùy task. Dùng Conventional Commits và gom mỗi task đã test vào commit riêng trên nhánh triển khai.

## Review Focus

- Build matrix thành công một phần hoặc rerun publish tạo output khác attempt. Chỉ bộ digest đầy đủ từ cùng attempt được bàn giao. Task 1 và 2.
- Cache lạnh, cache bị dọn hoặc export lỗi. Vẫn có thể build và publish image đúng SHA. Import dùng riêng scope tương ứng của từng service. Task 2.
- Rerun deploy có attempt mới, hoặc run cũ hoàn thành sau bản mới. Dùng đúng artifact đã publish và so baseline dưới khóa để tránh ghi đè bản mới. Task 3 và 4.
- Pull, backup hoặc triển khai container bị lỗi giữa chừng. Dừng đúng giai đoạn, giữ journal và chặn bản khác cho tới khi xử lý xong. Task 3.
- Container chạy nhưng ứng dụng chưa sẵn sàng hoặc upstream cũ trả lỗi. Chỉ đánh dấu bản phát hành thành công sau readiness và kiểm tra HTTPS. Task 3 và 5.

## Bố cục file

| File | Trách nhiệm |
| --- | --- |
| `.github/workflows/ci.yml` | CI hiện có và hai job gọi workflow phát hành |
| `.github/workflows/publish-images.yml` | Ma trận build, cache, push GHCR và xuất manifest |
| `.github/workflows/deploy-ec2.yml` | Kiểm tra bản phát hành, xác minh baseline và gọi EC2 |
| `scripts/deploy/release-services.json` | Danh mục service, build context, Dockerfile và thứ tự rollout |
| `scripts/deploy/release-manifest.sh` | Tạo và kiểm tra manifest dùng ở runner và EC2 |
| `scripts/deploy/ec2-release.sh` | Trạng thái, cập nhật Compose, journal, smoke checks và rollback trên EC2 |
| `scripts/deploy/test-release-manifest.sh`, `scripts/deploy/test-ec2-release.sh` | Kiểm tra hợp đồng manifest và các tình huống lỗi khi triển khai |
| `docs/quy-trinh-deploy-rikkei-jobs.md` | Cấu hình GitHub/EC2, phát hành, xử lý lỗi và khôi phục |

## Task 1. Chốt danh mục image và hợp đồng release

**Interface** `release-manifest.sh assemble DIGEST_DIR` đọc output matrix và in manifest. `release-manifest.sh validate FILE` trả mã 0 với manifest hợp lệ. Runner kiểm tra thêm dữ liệu kỳ vọng từ GitHub context trước khi kết nối EC2.

- [x] Viết `test-release-manifest.sh` với một fixture đủ 11 service. Tạo trường hợp thiếu hoặc trùng service, service ngoài danh mục, namespace GHCR sai, digest sai định dạng và digest từ attempt khác. Chạy `bash scripts/deploy/test-release-manifest.sh` để xác nhận test chưa pass trước khi có script.
- [x] Thêm danh mục 11 service đúng tên Compose. Đặt thứ tự `mock` → tám service backend theo thứ tự đã đối chiếu trên EC2 → `api-gateway` → `web`. Context là `mock/`, `server/` hoặc `web/`, dùng Dockerfile tương ứng.
- [x] Triển khai assemble và validate. Dùng manifest schema `1` với `repository`, `git_sha`, `ci_run_id`, `ci_run_attempt`, `platform`, `images`. Mỗi image chỉ nhận đường dẫn GHCR đúng service và digest SHA-256. Dữ liệu các matrix job phải cùng SHA, run ID, attempt và platform.
- [x] Chạy lại `bash scripts/deploy/test-release-manifest.sh`. Xác nhận manifest hợp lệ có đủ 11 digest và các fixture lỗi trả mã khác 0.

## Task 2. Gắn build và push GHCR vào CI

**Interface** `publish-images.yml` nhận `git_sha`, `platform` và trả `artifact_id`, `publish_attempt`. GitHub repository variable `CD_IMAGE_PLATFORM` nhận kiến trúc đã kiểm tra trên EC2, ví dụ `linux/amd64`.

- [x] Thêm reusable workflow và lấy matrix từ `release-services.json` tại `git_sha`. Dùng action Docker chính thức được pin theo commit. Checkout đúng SHA, đăng nhập GHCR bằng `GITHUB_TOKEN`, build và push một image mỗi service. Web dùng `NEXT_PUBLIC_API_URL=/api/v1`, `NEXT_PUBLIC_LMS_MOCK=portal` và `NEXT_PUBLIC_LMS_LOGIN_URL` rỗng.
- [x] Đặt `cache-from: type=gha,version=2,scope=cd-main-${{ matrix.service }}` và `cache-to: type=gha,version=2,scope=cd-main-${{ matrix.service }},mode=max,ignore-error=true`. Gắn tag theo SHA, run ID và attempt. Mỗi job upload metadata digest riêng theo service và attempt.
- [x] Dùng job tổng hợp sau matrix để chạy `release-manifest.sh assemble`. Upload `ec2-release-<attempt>`, xuất hai output và ghi thời gian build theo service vào summary. Nếu thiếu digest, kết thúc publish mà chưa tạo artifact release.
- [x] Thêm job `publish-images` vào `ci.yml` với `needs: [mock-contracts, backend-build, frontend-build, cd-contracts]` và điều kiện push `main`. Chạy `actionlint` tại thư mục gốc. Khi dùng actionlint 1.7.12, bỏ qua đúng cảnh báo schema chưa nhận `concurrency.queue`, tính năng đã có trong tài liệu GitHub. PR và push `test` tiếp tục chạy CI hiện có.
- [ ] Khi nghiệm thu với deploy đang tắt, quan sát hai run `main` liên tiếp có Docker context và build args tương đương. Xác nhận run đầu build được với cache lạnh, run sau import đúng scope và log có layer `CACHED`. Xác nhận run CI lỗi hoặc matrix lỗi không sinh manifest đủ điều kiện deploy. Đo thời gian theo log Buildx và job summary.

## Task 3. Làm lệnh cập nhật và khôi phục trên EC2

**Interface** `ec2-release.sh status` in JSON gồm baseline và trạng thái journal. `ec2-release.sh apply` đọc JSON từ stdin gồm `expected_baseline`, `migration_backup_required` và `release`. `ec2-release.sh rollback` là lệnh dành cho người vận hành tại host và dùng bản trước đã ghi trong journal. Host đọc project, thư mục runtime, URL HTTPS và vị trí lưu trữ từ cấu hình cục bộ.

- [x] Viết `test-ec2-release.sh` dùng lệnh Docker và HTTP giả lập để ghi thứ tự gọi. Assert pull/backup lỗi không gọi `compose up`, baseline lệch bị từ chối, release hiện tại không tạo lại container, mất kết nối tạo trạng thái có thể tiếp tục và readiness lỗi không cập nhật con trỏ release. Chạy test trước khi cài script.
- [x] Triển khai preflight dưới khóa `flock`. Kiểm tra manifest và baseline, resolve digest thành image ID đúng platform và so với container hiện tại. Pull toàn bộ phần cần đổi trước khi mutate. Giữ image cũ và snapshot override. Tạo backup PostgreSQL khi yêu cầu và kiểm tra danh mục bằng `pg_restore -l`.
- [x] Ghi journal trước thao tác đầu tiên. Tạo lớp override chỉ chứa `image`. Cập nhật từng service bằng `docker compose up -d --no-deps --no-build --pull never --wait --wait-timeout 270`. Áp dụng readiness phù hợp với runtime. Nếu cần làm mới upstream, kiểm tra cấu hình Nginx trước khi reload và xử lý gateway theo runbook.
- [x] Kiểm tra HTTPS với `/login?tab=hr`, `/api/v1/public/jobs`, `/lms-demo/session` và `/api/v1/auth/google/config`. Đối chiếu status, kiểu phản hồi và image thực tế. Sau khi đạt, cập nhật baseline, ghi thời gian và số container được tạo lại. Nếu deploy dở, tiếp tục cùng release dựa trên journal hoặc rollback bản trước khi xử lý release khác.
- [x] Triển khai rollback cho trường hợp schema tương thích, dùng image đã giữ tại host và chạy lại các kiểm tra HTTPS. Khi schema chưa xác minh, chuyển ca vận hành sang runbook PostgreSQL.
- [x] Chạy `bash -n scripts/deploy/ec2-release.sh` và `bash scripts/deploy/test-ec2-release.sh`. Xác nhận thứ tự preflight/pull/backup trước mutate, smoke checks trước cập nhật baseline và rollback không phụ thuộc GHCR.

## Task 4. Nối publish thành công với deploy tự động

**Interface** `deploy-ec2.yml` nhận `git_sha`, `artifact_id`, `publish_attempt`, `platform`. Đọc `EC2_HOST`, `EC2_USER` từ environment variables và `EC2_SSH_PRIVATE_KEY`, `EC2_SSH_KNOWN_HOSTS` từ environment secrets.

- [x] Thêm job `deploy-ec2` với `needs: publish-images`. Dùng cùng điều kiện push `main` và kiểm tra `CD_EC2_ENABLED == 'true'`. Đặt environment `production-ec2` bên trong reusable workflow và nhóm concurrency `production-ec2` với `queue: max` và `cancel-in-progress: false`.
- [x] Tải artifact theo ID từ `needs.publish-images.outputs`. Kiểm tra repo, SHA, platform, CI run ID và attempt của job publish. Rerun deploy dùng attempt từ output publish, không lấy attempt hiện tại của deploy thay thế.
- [x] Dùng OpenSSH với host key đã xác minh và tài khoản deploy riêng. Lấy baseline đang chạy, kiểm tra commit ancestry với `git merge-base --is-ancestor` và xác định thay đổi Flyway bằng Git diff của các thư mục migration. Khi không đối chiếu được schema của baseline đầu tiên, gửi `migration_backup_required=true`. Chuyển cùng baseline đã đọc cho script apply để kiểm tra lại dưới khóa. Giới hạn SSH key ở các thao tác `status` và `apply` của script do người vận hành cài trên host.
- [ ] Kiểm tra `actionlint`. Chạy thử với runner và host kiểm thử hoặc fixture transport. Xác nhận artifact sai bị chặn trước SSH, job deploy bị skip khi publish lỗi hoặc cờ tắt, và mở lại job deploy đơn lẻ vẫn dùng đúng manifest đã publish.

## Task 5. Bàn giao và bật CD trên EC2

- [x] Cập nhật [runbook EC2](../../quy-trinh-deploy-rikkei-jobs.md) với biến GitHub, quyền GHCR, cách lấy release ID, xử lý deploy dở và thao tác rollback. Giữ hướng dẫn deploy thủ công hiện có làm quy trình vận hành khi xử lý sự cố.
- [ ] Cùng người vận hành đối chiếu kiến trúc, Dockerfile và build args thật, project Compose, đường SSH và quyền đọc package. Ghi baseline đang chạy, kiểm tra image cũ đã được giữ, cài script và thực hiện kiểm tra kết nối. Chạy thử rollback không đổi schema ở môi trường tách biệt.
- [ ] Đưa workflow lên `main` với `CD_EC2_ENABLED` chưa bật. Quan sát lần publish đầu và lượt cache ấm. Xác nhận EC2 pull được đủ image theo digest và manifest trỏ đúng SHA. Bật cờ trong khung deploy được chọn.
- [ ] Tại lần push `main` tiếp theo, xác nhận CI → publish → deploy chạy theo thứ tự, bốn smoke checks qua HTTPS thành công và 11 container ứng dụng khớp manifest. Lưu release ID, thời gian build, thời gian deploy và số container bị tạo lại. Nếu lỗi, dùng journal và bản rollback đã giữ trước khi cho chạy release tiếp theo.
