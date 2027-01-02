# Cài đặt bộ điều phối trên Linux

Mỗi đích dùng một bản cài cố định ngoài cây ứng dụng và một tài khoản vận hành tin cậy có Node 24, npm, Bash, util-linux (flock, setsid) và Docker Compose v2 hỗ trợ !reset. Không cấp quyền Docker hay quyền đọc host.json cho tester từ xa. Cài từ mã đã duyệt đúng git_sha, không chạy tệp do người gửi yêu cầu cung cấp.

1. Trong scripts/sample-data, tạo image bằng `docker build --build-arg REVISION="$(git rev-parse HEAD)" -t "$IMAGE" .`. Cấp image qua quy trình phát hành của quản trị viên, đặt tool theo digest và tải trước trên máy đích. Chỉ dùng image PostgreSQL 16, MailHog, Node 24 Alpine và 11 image ứng dụng đã ghim digest và có sẵn tại chỗ. Không chạy seed trong quy trình deploy.
2. Sao chép ops/host.example.json ra ngoài Git, chmod 600. Thay mọi giá trị mẫu. stateDir phải chính là STATE_DIR của deploy cho project. Đọc revision và releaseId từ current.json, kiểm tra deployment.json đã complete. Sau mỗi lần đổi release phải cài bản tương thích. Local dùng thư mục trạng thái riêng cho từng project, current.json cùng cấu trúc gồm git_sha, release_id, images (theo digest) và image_ids (ID thực tế của Docker) cho 11 service. Local có thể thiếu deployment.json. Không dùng baseline hoặc tag rollback thay digest.
3. Cài bằng `bash ops/install.sh /private/host.json /opt/jobs-samples/local-v1` với hai đường dẫn tuyệt đối, đích mới, không symlink. Thư mục cha và stateDir chỉ cho quản trị viên ghi. ops/host.json tại đích là bản dùng thực tế. Giữ bí mật ngoài lệnh, Git, log và báo cáo. Tại bản cài, local gọi `bash ops/execute.sh seed --env local --size compact` để xem trước. Subject phải là tên tài khoản hệ điều hành hiện tại. Đích từ xa dùng trình xác thực riêng trước khi gọi launch. Không truyền subject bằng cờ.
4. Giữ allowWrites=false tới khi hoàn thành kiểm tra. Chỉ cấp read, manage:run hoặc write:shared theo công việc. Không đặt manageAllRuns cho tester. Tách password (mật khẩu HR mẫu mới, 16–72 byte) khỏi khóa dịch vụ và mật khẩu cổng. Không đổi tài khoản cũ. requiredBytes phải đủ cả dung lượng DB dump, tài sản và dữ liệu mới.

## Bộ chung

Dùng project có mạng mặc định `<project>_rikkei-network` và ba volume Compose sẵn có profile_files, company_uploads, recruitment_cvs. Đặt compose.samples.yaml sau các tệp Compose nền và trước compose.release.yaml do deploy sinh ra. Đặt proxyService theo tên service thật, nginx trên EC2 hoặc caddy cho compose.prod.yaml. Kiểm tra bằng `docker compose … config --quiet` với cùng project và tệp biến riêng. Giữ các cờ bảo vệ gửi thư, AI và đăng nhập khi phục vụ mẫu. Overlay tắt các tác vụ ghi định kỳ trong cửa sổ bảo trì. Sau khi mở lại, có thể bật lại lịch đã kiểm tra theo quy trình vận hành. Không thêm tool vào danh sách service deploy.

### MailHog trên EC2

Cấu hình mặc định của `compose.samples.yaml` không công bố cổng MailHog. Nếu EC2 đang chạy MailHog với duy nhất giao diện `127.0.0.1:8025->8025/tcp`, có thể giữ nguyên container khi xem trước và khi ghi bộ chung. Không chạy lại MailHog chỉ để đổi cổng vì thư được giữ trong bộ nhớ. Không chuyển tiếp giao diện này qua proxy công khai. Cổng SMTP 1025 phải nằm trong mạng Docker. Công cụ chặn địa chỉ lắng nghe công khai, nhiều địa chỉ, cổng khác và trường hợp tương tự trên dịch vụ khác.

### Chuyển giao Campus trên EC2

Khi chưa có `sample-catalog/active.json`, công cụ đọc phiên bản `base` mà không tạo tệp. Không tự tạo hoặc ghi đè tệp này để chạy thử. Nếu tệp tồn tại nhưng hỏng, là liên kết hoặc đang chuyển phiên bản, dừng và đối chiếu trạng thái Campus trước khi tiếp tục.

1. Tạm dừng CD và tác vụ ghi, đợi khóa deploy trống. Nếu mock còn lưu trong bộ nhớ, hoàn tất stage-campus và chuyển sang release hỗ trợ lưu tệp theo runbook EC2 trước. Bước đó dùng UID 1000. Giữ LMS_LEGACY_IMAGE_ID gốc. Không chạy lại stage-campus khi đã chuyển sang UID 10001.
2. Dừng nhận yêu cầu, đợi xử lý xong, đối chiếu dữ liệu đang phục vụ với enrollments.json và dừng mock. Sao lưu riêng toàn bộ cây Campus, gồm sample-catalog nếu đã có. Chuyển quyền sở hữu cây gốc đã kiểm tra sang 10001:10001 cho mock và tool. Giữ thư mục riêng tư ngoài runtime, không symlink. Dùng **một** thư mục đang hoạt động, không chia bản sao cho seed và deploy. backupDir phải là thư mục khác, riêng tư và UID 10001 đọc ghi được.
3. Giữ nguyên thư mục đó trong LMS_STATE_DIR tại /etc/rikkei-jobs/release.conf, SAMPLE_CAMPUS trong COMPOSE_ENV_FILE và campusDir trong ops/host.json. Cấp trình điều phối tin cậy quyền đọc cấu hình root có sẵn, không mở quyền đọc công khai. Ví dụ dưới đây bổ sung vào cấu hình thực của runbook, giữ nguyên RUNTIME_DIR, PUBLIC_URL và các giá trị đã kiểm chứng khác.

```bash
STATE_DIR=/var/lib/rikkei-release
LMS_STATE_DIR=/var/lib/rikkei-release/campus
COMPOSE_PROJECT=rikkei
NGINX_SERVICE=nginx
COMPOSE_ENV_FILE=/etc/rikkei-jobs/production.env
COMPOSE_FILES=(compose.yaml compose.override.yaml /opt/jobs-samples/ec2-v1/compose.samples.yaml)
```

4. Cập nhật cả đường dẫn cuối COMPOSE_FILES khi đổi bản cài điều phối. Không đưa compose.release.yaml vào mảng này. Script deploy và rollback tự thêm nó cuối cùng. Đặt SAMPLE_CAMPUS=/var/lib/rikkei-release/campus trong tệp biến ví dụ trên. Tạo lại thủ công các service chịu thay đổi với đúng project, các tệp trên và cuối cùng là compose.release.yaml hiện tại, giữ nguyên image đã duyệt. Deploy chỉ tạo lại service đổi image nên không thể dùng nó để tự kích hoạt overlay.
5. Trước khi mở ghi hoặc bật lại CD, kiểm tra lệnh bên dưới tại bản cài, thay đường dẫn và tên project theo máy. Kiểm tra này cũng chạy tự động trước mỗi lệnh shared trên EC2. Nó đối chiếu cấu hình gốc và cấu hình sau khi ghép overlay phát hành. Trình điều phối còn kiểm tra bind đang chạy, UID và nội dung enrollments.json so với snapshot trong bộ nhớ. Kiểm tra lại sau mỗi rollout và rollback.

```bash
bash ops/check-campus.sh /var/lib/rikkei-release /var/lib/rikkei-release/campus rikkei nginx
```

6. Khi rollback giữa hai bản tương thích, giữ overlay và UID 10001 cùng mount hiện tại. Nếu cần trở lại bản cũ chỉ hỗ trợ UID 1000 hoặc bộ nhớ, dừng ghi và CD, tắt công cụ mẫu, sao lưu và đối chiếu dữ liệu **mới nhất** trước khi bỏ overlay và chuyển quyền cây đang dùng về 1000:1000. Chỉ hoàn nguyên sau khi đã xác minh phiên bản cũ xử lý được dữ liệu hiện tại. Dùng quy trình restore của runbook với mock cũ và đối chiếu lại ghi danh, điểm, thời gian trước khi mở ghi. Không thay bằng bản sao cũ. Không dùng tag rollback để seed.

### Vận hành bộ chung

- Cấp LMS_SAMPLE_KEY riêng, LMS_PORTAL_ORIGIN, LMS_PORTAL_HASH, LMS_PORTAL_STAFF_HASH qua cấu hình bảo mật. Giữ thông tin cổng cũ và khóa quản trị riêng. Cấu hình LMS_SERVICE_KEY và INTERNAL_SERVICE_KEY khớp giữa các service. Giữ MailHog nội bộ và provider mock. Kiểm tra đường đăng nhập portal thực tế, lịch sử Flyway và preview trước khi ghi.
- Trước apply, ngừng nhận yêu cầu, chờ hết yêu cầu đang xử lý rồi dừng proxyService của project (nginx hoặc caddy) bằng Compose. Đóng các lối vào khác, bao gồm công cụ quản lý DB, proxy ngoài và người ghi trực tiếp. Giữ gateway nội bộ hoạt động. Chỉ sau khi đã kiểm tra mới đặt maintenance và allowWrites thành true trong cấu hình đã cài. Giữ điều kiện này đến hết thao tác. Khóa deploy không ngăn thao tác Docker trực tiếp của quản trị viên.
- Thêm `--apply` vào lệnh đã kiểm tra. Sau khi thành công chạy `bash ops/execute.sh verify --env local --size compact` với đúng đích và nhóm đã nạp. Đặt lại maintenance=false, mở lại đúng proxy sau kiểm tra. Khi có lỗi hãy giữ cửa sổ bảo trì, kiểm tra registry và backup, chỉ thử lại cùng yêu cầu sau khi xác minh nguyên nhân. Không phục hồi đè lên DB chung. Chạy lại cùng lệnh nếu công bố Campus bị gián đoạn sau khi SQL đã hoàn tất.
- Để kiểm tra tìm kiếm sau công bố, đăng nhập HR mẫu đã được cấp quyền, chọn tin APPROVED do chính HR đó tạo và mở danh sách ứng viên. Lần gọi GET /api/v1/jobs/{id}/candidates?size=1 có thể bắt đầu đồng bộ. Tải lại sau khi đồng bộ, kiểm tra ứng viên công khai phù hợp xuất hiện, ứng viên riêng tư không xuất hiện. Đây là hoạt động nghiệp vụ tạo phiên và liên kết chỉ mục, có thể khiến thao tác dọn bị chặn do tham chiếu ngoài bộ mẫu.

## Bản sao

Dùng DB điều phối PostgreSQL 16 riêng trên máy hiện có. Cấp quyền tạo schema sample_data trong DB này, không trỏ registry tới DB nghiệp vụ. Cấp hash bcrypt riêng cho từng tester (cost 10–14), quyền read và manage:run. Domain local là localhost. Ngoài local cần chứng chỉ, domain, proxy và routes theo ops/routes.sh. Không chỉnh quyền sau khi công bố nếu chưa thu hồi route.

Chỉ bật sau đo tải cho hai lượt đồng thời, kể cả edge. Thêm capacity[env] chứa peak, limit, reserve (mỗi trường là đối tượng ram và disk tính theo byte, cpu theo millicore) và startupMs. Giới hạn phải bao gồm hai đỉnh cùng dự phòng. Không có cấu hình này thì không cấp phát. Lệnh xem trước là `bash ops/execute.sh seed --env local --scope run --scenario UT-OFFER-01 --requestId req-1`. Thêm --apply để tạo. Dùng --runId thay cho --scenario và --requestId khi kiểm tra, đặt lại hay dọn. Đặt lại cùng runId tạo thế hệ mới. Không xóa khóa hoặc tài nguyên thủ công khi tác vụ còn chạy.
