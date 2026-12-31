# Quản lý dữ liệu mẫu từ GitHub Actions

## Cấu hình từng đích

1. Hoàn tất [cài đặt máy đích](README.md), dùng đúng bản phát hành từ `main`. Giữ `allowWrites=false` trong lúc kiểm tra. Bảo vệ nhánh và yêu cầu duyệt thay đổi workflow. Tạo GitHub Environment tương ứng `ec2`, `demo` hoặc `staging`, chỉ cho phép nhánh `main`, yêu cầu duyệt và chặn tự duyệt. Local dùng `ops/execute.sh`.
2. Thêm `oidc` trong bản `host.json` riêng. Đặt `repository` theo tên chính xác `owner/repo`, `repositoryId` là chuỗi chữ số ID kho và `subject` là giá trị `sub` chính xác theo [cấu hình OIDC của kho](https://docs.github.com/en/actions/reference/security/oidc) cho Environment này. Kiểm tra định dạng có ID bất biến nếu kho sử dụng. Máy cần đồng hồ đồng bộ và HTTPS ra `token.actions.githubusercontent.com` để xác minh chữ ký. Giữ riêng `stateDir` qua các lần phát hành. Quản trị viên có thể dọn tệp rỗng `sample-proof-*` cũ hơn một ngày.
3. Trong `actors`, dùng `subject` dạng `github-<actor_id>` theo ID tài khoản số đã xác nhận, thêm đúng đích vào `environments`. Cấp `read` cho status/verify, `manage:run` cho bản sao riêng, `write:shared` cho người vận hành bộ chung. Cấu hình riêng thông tin truy cập cổng theo hướng dẫn máy đích. Không nhập bí mật hoặc thông tin cá nhân vào form.
4. Dùng cặp khóa SSH riêng cho từng Environment. Giới hạn khóa công khai trong `authorized_keys` của tài khoản vận hành bằng `restrict,command="/đường/dẫn/cài/ops/sample-ssh.sh"` trước loại khóa. Không dùng khóa deploy. Đặt hai secret của Environment là `SAMPLE_SSH_PRIVATE_KEY` và `SAMPLE_SSH_KNOWN_HOSTS` với khóa máy chủ đã đối chiếu độc lập.
5. Đặt biến Environment `SAMPLE_HOST`, `SAMPLE_USER` và `SAMPLE_RELEASE_ID` (giá trị `release_id` dạng số-lượt trong `current.json`). Cập nhật sau khi đổi bản phát hành. SHA của workflow phải khớp `revision` đã cài và `git_sha` đang chạy. Nếu đầu nhánh đã thay đổi, chờ phát hành khớp trước khi dùng.

## Thao tác

Trong **Manage Sample Data**, chọn **Run workflow** trên `main`. Bắt đầu với `status` và bật `dry-run`. Xem trước đúng thao tác trước khi tắt `dry-run` cho lệnh ghi. Với bản sao, chọn `run`, `seed`, [mã kịch bản](../../../docs/sample-data/scenarios.md) và `requestId` duy nhất. Dùng `runId` nhận được cho các lệnh tiếp theo.

Nếu mất kết nối lúc tạo, dùng **Run workflow** mới bằng chính tài khoản đó, giữ nguyên `requestId` và mọi tham số để nhận lại bản sao đã đăng ký. Không dùng **Re-run jobs** vì lượt chạy lại bị chặn. Với thao tác khác, kiểm tra trạng thái trước khi quyết định gửi tiếp. Chỉ mã thoát 0 xác nhận hoàn tất.
