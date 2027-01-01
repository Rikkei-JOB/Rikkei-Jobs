# Vận hành dữ liệu mẫu

Bộ chung (10A) hiển thị cho người dùng có quyền và tham gia tìm kiếm, báo cáo. Mỗi bản sao (11B) có chủ sở hữu, URL, DB, Campus, tệp và phiên riêng. Đặt lại một bản sao tạo thế hệ mới. Nếu máy thiếu tài nguyên cho hai bản sao, giữ 11B tắt và đánh giá 10A riêng. Không cấp thêm máy hoặc chuyển kịch bản ghi sang bộ chung.

## Nghiệm thu tại máy thử

Từ gốc repo, chuẩn bị Java 21, Maven, Node 24, Bash, Docker Compose với Linux containers, các image trong [hướng dẫn cài](../../scripts/sample-data/ops/README.md) và Chromium. Dùng checkout riêng, không dùng biến môi trường của server. Giữ dung lượng cho PostgreSQL 16, tệp, hai lần dựng bản sao và backup. Trên Windows chạy từ Git Bash với `SAMPLE_TEST_BASH` trỏ đến Git Bash nếu `bash` mặc định là WSL.

```bash
npm ci --prefix mock
npm ci --prefix web
npm ci --prefix scripts/sample-data
mvn -f server/pom.xml clean package
(cd web && npx playwright install chromium)
NEXT_PUBLIC_API_URL=/api/v1 NEXT_PUBLIC_LMS_MOCK=portal NEXT_PUBLIC_LMS_LOGIN_URL= npm run build --prefix web
node scripts/sample-data/test/acceptance.mjs --size=compact > compact.json
node scripts/sample-data/test/acceptance.mjs --size=full > full.json
```

Chạy lần lượt và chỉ tiếp tục khi mã thoát bằng 0. Giữ hai JSON bên ngoài Git. Mỗi lệnh tạo stack dùng một lần và chỉ ghi dữ liệu hư cấu. Xem tiến độ trên stderr. Kiểm tra `exit`, từng mục `criteria` và kết quả tương ứng trong `evidence`. Thiếu bằng chứng, test bị bỏ qua hoặc lỗi phải dừng. Giữ tên bài kiểm tra, giai đoạn, kích thước và vị trí lỗi để điều tra. Không gửi log thô, cấu hình Compose đã nội suy hay thông tin phiên.

| Mục | Bằng chứng cần xem |
|---|---|
| 1 | `shared` kiểm danh mục và liên kết, 12 tháng, lịch tương lai, 7 trạng thái đơn và 5 trạng thái offer. Đối chiếu phiên bản, ngày mốc và số lượng từng nhóm. |
| 2 | `shared` đăng nhập 116 hoặc 1.056 tài khoản mới và 6 tài khoản nền, kiểm chủ, chữ và ảnh của 100 hoặc 1.000 PDF, MailHog và trình duyệt. `access` kiểm cổng riêng. |
| 3 | `shared` đo seed lặp. `recovery` kiểm khôi phục sau mất phản hồi, đổi phiên bản và chạy nhóm khác thứ tự trên compact. `safety` và `host` kiểm khóa, cạnh tranh, xem trước. |
| 4 | `safety` khôi phục DB, registry, Campus và tệp từ backup vào nơi thử riêng, kiểm lỗi dump và dữ liệu ngoài phạm vi. `independent` gây lỗi backup khi reset A rồi tiếp tục đúng yêu cầu. |
| 5 | `workflow`, `host`, `safety` kiểm tham số, mã thoát và chặn giả mạo bằng giao tiếp mô phỏng. `capacity` đo hai bản sao khởi động đồng thời. |
| 6 | `independent` kiểm A và B, phiên cũ, sự kiện muộn, truy cập và reset chéo, Campus của B và báo cáo chung. |
| 7 | `shared` lọc đồng thời hồ sơ công khai có sẵn và hồ sơ mẫu, loại hồ sơ riêng tư. `independent` so tổng HR với DB gồm đơn mẫu và đơn đối chứng ngoài registry. |

`ms`, `elapsedMs`, `seedMs` và `repeatMs` tính bằng mili giây. `shared.bytes` là số byte nội dung đo được khi kiểm, không phải dung lượng đĩa cần cấp. `capacity.times` tính từ khi bắt đầu bài đo. Trừ `startup` khỏi `seed` để lấy thời gian chờ sẵn sàng. `capacity.peaks` là cực đại quan sát theo giai đoạn của từng project, gồm RAM MiB, số lõi và MiB lớp ghi cùng volume. `gaps` đếm lần thiếu mẫu Docker. Có thể bỏ sót đỉnh ngắn, image, log và chi phí hệ điều hành. Không cộng các cực đại khác thời điểm rồi coi đó là số đo cùng lúc.

Để đo thêm cả cổng truy cập, `independent.routed` lấy mẫu hai bản sao cùng lúc khi B đang chờ. Trong bài này, bộ đối chứng dùng nhóm demo, giữ web, gateway, identity, company, recruitment, DB, MailHog và Campus hoạt động, dừng các service khác sau khi nạp. JVM thử dùng heap tối đa 96 MiB, hai bản sao khởi động lần lượt. Bài đo `capacity` riêng dùng cấu hình Compose bản sao gốc trước khi mở cổng. Cần đo lại trên đích thực tế với tải nền, cổng, dự phòng và đĩa backup. Kết quả local không cấp quyền ghi EC2.

## Kiểm tra trước khi vận hành

1. Theo [cài đặt máy đích](../../scripts/sample-data/ops/README.md) và [xác thực workflow](../../scripts/sample-data/ops/dispatch.md). Đối chiếu release, SHA, digest, tài khoản được cấp quyền, khóa deploy, PostgreSQL điều phối riêng, DNS/TLS, route, thư mục bí mật, đường dẫn và UID Campus. Chỉ dùng MailHog, Meet và AI giả lập. Xác nhận chế độ đăng nhập, sáu tài khoản cũ và quyền admin. Không tự chạy seed khi deploy.
2. Xác minh đủ hai đỉnh CPU, RAM, đĩa cùng dự phòng. Cấu hình `capacity[env]` bằng byte, millicore và thời hạn khởi động bằng ms. Chỉ mở 11B khi đã đo và thử khôi phục. Không dùng ngân sách test làm mặc định.
3. Tại thư mục cài Linux, chạy lệnh dưới đây với tài khoản được cấp quyền. Local mặc định compact, EC2/demo/staging mặc định full. Ngày mốc theo Asia/Ho_Chi_Minh. Đối chiếu phiên bản, số lượng, cảnh báo, backup và liên kết. Khi có thay đổi phải xem trước lại.

```bash
bash ops/execute.sh status --env=local
bash ops/execute.sh verify --env=local --size=compact
bash ops/execute.sh seed --env=local --size=compact --group=all
bash ops/execute.sh update --env=local --size=compact --group=all
bash ops/execute.sh reset --env=local --size=compact --group=demo
bash ops/execute.sh clean --env=local --size=compact --group=demo
```

Đây là các lựa chọn độc lập. `status` và `verify` chỉ đọc. Nếu bộ chưa tồn tại, xác nhận đúng đích trống trước khi xem trước seed. Muốn ghi bộ chung, dừng nhận yêu cầu, chờ hết tác vụ ghi, dừng proxy, khóa các lối ghi trực tiếp và xác nhận cửa sổ bảo trì theo hướng dẫn cài. Chỉ sau khi duyệt mới bật `maintenance`, `allowWrites` và thêm `--apply` vào đúng một lệnh đã xem trước. Chạy lại status và verify đúng nhóm, kiểm Campus, tệp và MailHog trước khi tắt quyền ghi bảo trì và mở proxy. Kiểm tìm kiếm bằng HR sau công bố. Phiên và chỉ mục có thể tạo liên kết khiến lần dọn sau bị từ chối.

Với đích từ xa dùng **Manage Sample Data** trên main và Environment được duyệt, giữ dry-run để xem trước. Kiểm tra đúng release đang chạy. Chỉ gửi một dispatch mới tắt dry-run sau khi duyệt. Mất phản hồi thì kiểm status, gửi lại cùng nội dung và cùng requestId bằng dispatch mới. Không dùng lại token hoặc rerun workflow.

## Tạo và gỡ riêng một bản sao

Dùng quyền `read` và `manage:run`. Mỗi tester tự tạo bằng danh tính của mình. Chọn requestId mới cho lần tạo độc lập. Chỉ lần áp dụng thành công mới trả runId để dùng tiếp.

```bash
bash ops/execute.sh seed --env=local --scope=run --scenario=UT-OFFER-01 --requestId=offer-01
bash ops/execute.sh seed --env=local --scope=run --scenario=UT-OFFER-01 --requestId=offer-01 --apply
```

Đặt biến `RUN_ID` bằng UUID nhận được. Chỉ mở URL đúng thế hệ READY, dùng mật khẩu cổng của chính mình và thông tin nghiệp vụ được cấp riêng. Giữ kín URL. Kiểm tra từng lệnh dưới đây độc lập.

```bash
bash ops/execute.sh status --env=local --scope=run --runId="$RUN_ID"
bash ops/execute.sh verify --env=local --scope=run --runId="$RUN_ID"
bash ops/execute.sh update --env=local --scope=run --runId="$RUN_ID"
bash ops/execute.sh reset --env=local --scope=run --runId="$RUN_ID"
bash ops/execute.sh clean --env=local --scope=run --runId="$RUN_ID"
```

Thêm `--apply` sau khi xem trước update, reset hoặc clean. Update yêu cầu bản sao chưa thay đổi. Reset bỏ tiến độ của chủ bản sao, giữ runId và mốc cũ, đổi thế hệ và URL. Clean thu hồi cổng và chỉ dọn tài nguyên thuộc đúng bản sao đã xác minh sau backup. Xác nhận trạng thái CLEANED, kiểm B vẫn đăng nhập được. Giữ lịch sử và backup riêng theo thời hạn của nhóm. Không dùng clean bộ chung hoặc xóa volume hàng loạt.

### Nâng cấp phiên bản

Trước khi đổi bản phát hành, hoàn tất các thao tác đang phục hồi. Phối hợp với từng chủ bản sao để xem trước và chạy `clean --apply` trên phiên bản cũ, kiểm tra backup và trạng thái CLEANED. Sau khi nâng cấp, dùng `seed` với requestId mới để nhận runId và URL mới. Bản sao mới không giữ tiến độ cũ.

Nếu SHA của công cụ hoặc digest bất kỳ image nào khác lúc tạo bản sao, hoặc bản sao cũ thiếu SHA, `reset` và `update` trả mã 4 (`RELEASE_MISMATCH`) trước khi thu hồi cổng. Không sửa registry để bỏ qua kiểm tra. Nếu đã đổi phiên bản, liên hệ người vận hành để khôi phục đúng bản phát hành cùng công cụ và image đã dùng trước khi tiếp tục thao tác dang dở. Với bản sao thiếu SHA, dọn trên bản cũ và tạo lại sau khi nâng cấp.

## Dừng và phục hồi

- Mã 2 báo tham số hoặc quyền sai. Mã 3 báo xung đột. Giữ nguyên dữ liệu và kiểm liên kết team, phiên, tệp và thế hệ. Mã 4 yêu cầu kiểm release, khóa, tài nguyên và điều kiện an toàn. Mã 5 báo thao tác chưa hoàn tất. Xem status và nhật ký riêng trước khi tiếp tục.
- Khi backup lỗi hoặc gặp RECOVERY_REQUIRED, giữ cổng đóng. Kiểm tra chủ sở hữu, registry, pha gần nhất, manifest, checksum, dung lượng và các volume. Không xóa khóa, sửa registry hoặc bỏ qua kiểm tra. Sau khi khắc phục, thử lại đúng thao tác và phạm vi ban đầu. Nếu kiểm kê lệch, giữ nguyên cho quản trị viên đối soát.
- Nếu cần phục hồi thủ công, sao chép backup đã xác minh vào nơi cô lập, dùng PostgreSQL 16 và `pg_restore --exit-on-error` vào DB trống. Khôi phục đồng bộ profile_files, company_uploads, recruitment_cvs, mock và đối chiếu campus.json với catalog cùng enrollments.json. Kiểm nội dung tệp, ID, quyền, dữ liệu team và verify trên bản thử. Chỉ chuyển sang dữ liệu đã kiểm theo quy trình phục hồi được duyệt. Không ghi đè DB chung hoặc mở lại URL cũ. Rollback image không tự hoàn tác dữ liệu.
