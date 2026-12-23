# CD cho Rikkei Jobs với GitHub Actions, GHCR và EC2

## Mục tiêu

Mỗi lần push lên `main`, kể cả khi merge PR vào `main`, GitHub Actions chạy CI cho commit ở đầu nhánh. Khi CI xanh, workflow build và push image lên GHCR. Khi bộ image và manifest đã được publish thành công, workflow tự deploy đúng bản đó lên stack Nginx hiện tại trên EC2. Push lên `test` và các sự kiện PR tiếp tục dùng CI.

## Phương án đã chọn

**Phương án A đã sửa** dùng `main` làm nhánh phát hành production. Merge vào `main` có thể cập nhật dịch vụ đang chạy, nên áp dụng review và CI bắt buộc cho PR vào nhánh này.

Dùng `needs` để giữ các bước trong cùng một run. Mỗi job chỉ chạy khi các job mà nó phụ thuộc đã thành công. [GitHub Actions workflow syntax](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#jobsjob_idneeds)

```text
push main → CI → publish-images → deploy-ec2 → smoke checks
```

## 1. Build và publish

- Thêm job `publish-images` vào [CI hiện tại](../../../.github/workflows/ci.yml), với `needs: [mock-contracts, backend-build, frontend-build, cd-contracts]`. Job chỉ chạy khi `github.event_name == 'push'`, `github.ref == 'refs/heads/main'` và các job kiểm tra đều thành công. Job gọi `publish-images.yml` bằng `workflow_call` và truyền SHA đã qua CI. Checkout đúng SHA đó trong mọi job build. [Reusable workflows](https://docs.github.com/en/actions/how-tos/reuse-automations/reuse-workflows)
- Build đủ 11 image ứng dụng gồm `mock`, tám Spring services (`identity`, `profile`, `company`, `recruitment`, `learning`, `internship`, `assessment`, `ai`), `api-gateway` và `web`. Dùng tên service đúng theo Compose. Dùng Dockerfile trong repo sau khi đối chiếu với Dockerfile và thay đổi riêng đang dùng trên EC2. Đóng gói các khác biệt thực sự cần thiết vào repo trước khi phát hành. Chốt kiến trúc EC2 từ máy đích và cấu hình đúng platform trong build.
- Dùng Buildx và ma trận theo service. Push bằng `GITHUB_TOKEN` với `contents: read` và `packages: write` ở job publish. Dùng package private dạng `ghcr.io/rikkei-job/rikkei-jobs-<service>`. Gắn tag `sha-<git-sha>-<run-id>-<attempt>` để tra cứu, và ghi digest trả về từ registry để deploy. Dùng nhãn OCI source và revision để đối chiếu repo và commit. [GitHub Container Registry](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry)
- Thêm Buildx cache trên GitHub Actions cho từng service. `cache-from` dùng `type=gha,version=2,scope=cd-main-<service>`. `cache-to` dùng cùng scope với `mode=max,ignore-error=true` để lưu cả layer trung gian và cho phép publish tiếp nếu export cache thất bại. Scope ổn định qua các commit. Khi cache chưa có hoặc bị dọn, Buildx dựng lại các layer cần thiết. Chỉ dùng digest từ image đã push để tạo manifest. [Docker Buildx · GitHub Actions cache](https://docs.docker.com/build/cache/backends/gha/)
- Web nhận `NEXT_PUBLIC_API_URL=/api/v1`, `NEXT_PUBLIC_LMS_MOCK=portal` và `NEXT_PUBLIC_LMS_LOGIN_URL` rỗng, theo runbook hiện tại. Đối chiếu các biến công khai khác của bản đang phục vụ trước khi chốt image đầu tiên. Giá trị được nhúng lúc build. Cấu hình runtime và bí mật tiếp tục nằm trên EC2. [Cấu hình LMS và Google](../../lms-google-production.md) · [Dockerfile web](../../../web/Dockerfile)
- Mỗi job matrix lưu digest kèm service và SHA. Job tổng hợp chỉ phát hành `release.json` khi có đúng một digest cho mỗi service, cùng SHA, platform và lần chạy. Manifest gồm `schema_version`, `repository`, `git_sha`, `ci_run_id`, `ci_run_attempt`, `platform` và bản đồ `images` từ tên service đến `ghcr.io/…@sha256:…`. Lưu dưới artifact `ec2-release-<attempt>` và trả ID artifact cùng attempt từ job tổng hợp qua output của workflow. Ghi SHA và mã `<run-id>-<attempt>` vào job summary. Dùng thời hạn lưu artifact do repo và tổ chức cấu hình. Khi build lỗi giữa chừng, các image đã push chỉ là kết quả lẻ. Chạy lại toàn bộ CI để tạo bộ digest cùng attempt. [Workflow artifacts](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts)

Build đủ bộ ở v1 để một SHA luôn có manifest hoàn chỉnh, kể cả khi thay đổi nằm trong thư viện dùng chung. Dockerfile Java hiện copy toàn bộ context `server/`, nên một thay đổi trong context có thể khiến nhiều service phải chạy lại Maven dù chúng có scope cache riêng. Nhãn OCI revision theo commit làm đổi image ID khi phát hành SHA mới, kể cả trên cache hit, nên một bản phát hành mới sẽ tạo lại cả bộ container v1. Chạy lại cùng release đã thành công chỉ kiểm tra bản đang chạy. Ghi thời gian build theo service, thời gian deploy và số container được tạo lại trong summary sau mỗi đợt. Dùng kết quả đó để quyết định có cần tối ưu build và dùng lại image của service không đổi hay không.

## 2. Workflow Deploy EC2

Thêm job `deploy-ec2` với `needs: publish-images`. Job chỉ chạy cho push lên `main` và gọi `deploy-ec2.yml` bằng `workflow_call`. Workflow nhận ID artifact và attempt từ output của `publish-images`. Dùng GitHub Environment `production-ec2`, giới hạn nhánh `main`. Một biến repository `CD_EC2_ENABLED` mặc định tắt để có thể kiểm tra bản publish đầu tiên và chuẩn bị baseline trên EC2. Sau khi cấu hình xong, đặt biến thành `true`. Các lần push lên `main` sau đó tự deploy khi publish thành công. [Reusable workflows](https://docs.github.com/en/actions/how-tos/reuse-automations/reuse-workflows) · [GitHub Environments](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)

Workflow tải artifact theo ID trong cùng run và kiểm tra `release.json` khớp repo, SHA và build attempt do job publish trả về. Khi chỉ rerun job deploy, vẫn dùng artifact từ attempt đã publish thành công. Đối chiếu platform, danh sách service và namespace GHCR trước khi chuyển manifest. Trước khi áp dụng, xác nhận SHA đích đi tiếp từ bản đang chạy. Dưới khóa trên EC2, kiểm tra baseline vẫn trùng với bản vừa đối chiếu để ngăn deploy cũ ghi đè bản mới. Artifact thiếu, digest thiếu hoặc manifest không hợp lệ làm job thất bại trước khi cập nhật container.

Đề xuất dùng OpenSSH như runbook hiện tại, qua đường mạng CI đã được team cho phép, với tài khoản deploy riêng và host key đã xác minh. Job chỉ SSH để chuyển manifest và gọi lệnh triển khai đã cài sẵn trên EC2. Khóa SSH nằm trong environment secret. EC2 dùng PAT classic có quyền `read:packages`, thuộc tài khoản vận hành có quyền đọc các package tương ứng. Xác minh runner có đường tới SSH trước lần chạy đầu. Tệp môi trường, cấu hình Nginx và backup PostgreSQL nằm trên EC2. [Runbook EC2](../../quy-trinh-deploy-rikkei-jobs.md) · [GHCR authentication](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry#authenticating-to-the-container-registry)

## 3. Triển khai trên EC2

1. Chạy trong thư mục Compose đang phục vụ production, dùng đúng project name. Giữ các lớp Compose hiện có và thêm một lớp `compose.release.yaml` chỉ khai báo image theo digest. Dùng khóa triển khai trên host bao gồm thao tác tự động và thủ công. GitHub Actions dùng một nhóm concurrency cố định với `queue: max` và `cancel-in-progress: false`. [GitHub Actions concurrency](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#jobsjob_idconcurrency)
2. Đối chiếu file release hiện tại với image thực tế của các container. Phân giải mỗi tham chiếu `repo@sha256:…` thành image ID local rồi so với image ID của container. Digest từ GHCR có thể là digest của OCI index. Nếu lệch do thao tác tay, dừng và báo để cập nhật baseline. Nếu bản đã chạy đủ và smoke checks xanh, kết thúc mà không tạo lại container. Kiểm tra dung lượng, `docker compose config --quiet`, kiến trúc và khả năng pull toàn bộ image cần đổi trước khi chạm vào service đang chạy.
3. Lưu manifest hoặc image ID đang chạy, lớp override và vị trí backup theo từng lần deploy. Giữ image cũ trước khi thay container. Với bản có service mang Flyway migration thay đổi, tạo bản sao PostgreSQL như runbook EC2 và xác nhận đọc được danh mục backup. Xác định cần backup bằng cách đối chiếu migration từ SHA đang chạy tới SHA đích. Nếu chưa xác minh được baseline hoặc tình trạng migration, xử lý như bản có migration.
4. Ghi journal trên host trước lần đổi đầu tiên, kèm baseline, bản đích và trạng thái từng service. Cập nhật các service lần lượt theo thứ tự đã đối chiếu với stack Nginx. Cập nhật mock và backend trước, sau đó gateway và web. Dùng `docker compose up -d --no-deps --no-build --pull never --wait` cùng timeout cho từng service. Với service chưa có healthcheck, kiểm tra readiness riêng trước khi qua bước tiếp theo. Kiểm tra upstream và DNS của Nginx/Gateway sau khi đổi container. Nếu Nginx cần làm mới upstream, chạy `nginx -t` trước reload. PostgreSQL, volume và chứng chỉ tiếp tục do stack hiện tại quản lý. [Docker Compose up](https://docs.docker.com/reference/cli/docker/compose/up/) · [Runbook EC2](../../quy-trinh-deploy-rikkei-jobs.md)
5. Chạy smoke checks HTTPS có timeout và retry với `/login?tab=hr`, `/api/v1/public/jobs`, `/lms-demo/session` và `/api/v1/auth/google/config`. Xác nhận status 200, định dạng HTML hoặc JSON phù hợp và image ID thực tế của container. Kiểm tra thêm kết quả migration khi có thay đổi schema. Chỉ cập nhật con trỏ bản đang chạy sau khi các bước thành công. Ghi SHA, digest, service, kết quả và thông tin backup vào log vận hành. Khi mất SSH hoặc deploy dở, lần chạy sau đối chiếu journal với container thực tế. Chỉ cho tiếp tục cùng bản phát hành hoặc rollback trước khi nhận bản khác.

## 4. Rollback

- Lỗi preflight, pull hoặc backup kết thúc trước khi đổi container.
- Nếu đổi container rồi gặp lỗi, dừng cập nhật các service kế tiếp và ghi rõ service đã đổi. Nếu xác nhận schema vẫn tương thích, người vận hành chạy lệnh rollback trên EC2 với manifest hoặc baseline trước đợt triển khai, rồi chạy lại smoke checks. Dùng đúng lớp override và image cũ đã giữ trên máy với `--no-build --pull never`. Cách này vẫn dùng được khi artifact GitHub đã hết hạn.
- Nếu Flyway đã đổi schema và chưa xác nhận tương thích, giữ dữ liệu và chuyển sang quy trình xử lý migration trong runbook. Việc phục hồi DB cần một quyết định vận hành riêng. Giữ ít nhất bản đang chạy và bản tốt trước đó trên EC2 và GHCR. Bản trước khi áp dụng CD có thể chỉ tồn tại dưới dạng image local, nên lưu image ID và gắn tag rollback riêng ngay khi ghi baseline.
- Trong v1, rehearsal rollback dùng một bản không đổi schema. Đoạn xử lý khi có migration được kiểm tra riêng theo runbook, trên môi trường tách khỏi dữ liệu production.

## 5. Bàn giao và nghiệm thu

| Hạng mục | Deliverable |
| --- | --- |
| CI và GHCR | Sửa `ci.yml`, thêm `publish-images.yml`, cấu hình Buildx cache theo service và sinh manifest đầy đủ theo đúng git SHA và build attempt. |
| Triển khai | Thêm `deploy-ec2.yml` và script nhận manifest, chạy preflight rồi tự cập nhật stack Nginx hiện tại. |
| Vận hành | Cập nhật runbook với cách bật quyền GHCR, cấu hình SSH, ghi baseline, bật CD, tra cứu release ID và rollback. |

Trước lần chạy thật đầu tiên, đối chiếu project Compose, image đang chạy, kiến trúc, Dockerfile dùng thực tế, đường SSH và quyền package. Kiểm tra manifest đã publish và chạy preflight trên EC2 trước khi bật `CD_EC2_ENABLED`. Nghiệm thu khi push `main` qua đủ CI, publish đủ digest và tự deploy. Thử thêm push `test`, PR, CI lỗi và build lỗi để xác nhận các trường hợp này không chạm EC2. Kiểm tra deploy lại cùng release, deploy đến sai thứ tự, smoke checks và rollback về đúng image trước đó.
