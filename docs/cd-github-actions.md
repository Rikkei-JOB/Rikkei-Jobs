# Triển khai Rikkei Jobs trên EC2

## Khi nào ứng dụng được cập nhật?

[CI Pipeline](../.github/workflows/ci.yml) kiểm tra mock, backend, frontend và logic triển khai. PR chỉ kiểm thử. Sau khi merge vào `test`, GitHub kiểm tra lại commit trên `test` và chỉ chạy **Deploy production** khi cả bốn job đã đạt. Push vào `main` không deploy. Không cần chạy script Caddy trên EC2.

Workflow dùng môi trường GitHub **production**. Trong Settings → Environments, giới hạn deployment branch là `test` và đặt người phê duyệt nếu nhóm cần duyệt thủ công. Duy trì bảo vệ nhánh `test`, đặc biệt khi sửa workflow, Dockerfile hoặc mã xử lý thông tin xác thực.

## Cấu hình một lần

Máy chủ hiện dùng Compose trong `~/rikkei/releases/nt08-20261220`. Xác nhận các lệnh sau trên EC2 bằng tài khoản vận hành trước khi bật CD.

```bash
cd ~/rikkei/releases/nt08-20261220
sudo -n docker compose config --quiet
sudo -n docker compose ps
git ls-remote https://github.com/Rikkei-JOB/Rikkei-Jobs.git refs/heads/test
df -h .
```

Máy cần Python 3, Git, curl, Docker Compose v2, quyền chạy Docker không tương tác, truy cập HTTPS ra GitHub và ít nhất 10 GiB trống. Script đọc API của repo công khai. Nếu repo chuyển sang private, cần cấu hình cơ chế đọc repo trước khi dùng tiếp. Runner phải kết nối được cổng SSH của EC2. Không mở rộng quyền mạng của máy chủ chỉ để xử lý lỗi kết nối.

### Cài lệnh SSH giới hạn

Dùng một khóa Ed25519 riêng cho CD. Không đưa khóa quản trị máy chủ vào GitHub. Ví dụ dưới đây dùng Bash, GitHub CLI đã đăng nhập và phiên SSH quản trị đã xác thực host key, chạy từ thư mục gốc repo. Đặt `HOST` là tên DNS hoặc IP của EC2 và `ADMIN_KEY` là đường dẫn đến khóa quản trị trên máy cá nhân. Chỉ cài bản [ec2.py](../scripts/deploy/ec2.py) đã kiểm tra. Lệnh này nằm độc lập với checkout trên EC2 nên mỗi lần thay đổi nó phải cập nhật bản đã cài.

```bash
set -euo pipefail
umask 077
: "${HOST:?Thiếu địa chỉ EC2}" "${ADMIN_KEY:?Thiếu đường dẫn khóa quản trị}"
dir=$(mktemp -d)
trap 'rm -f "$dir/key" "$dir/key.pub" "$dir/known_hosts"; rmdir "$dir"' EXIT
ssh-keygen -q -t ed25519 -N '' -C rikkei-actions-cd -f "$dir/key"
remote=(ssh -o StrictHostKeyChecking=yes -o IdentitiesOnly=yes -i "$ADMIN_KEY" "ubuntu@$HOST")
"${remote[@]}" 'umask 077; mkdir -p ~/rikkei/cd; cat > ~/rikkei/cd/ec2.py.new && mv ~/rikkei/cd/ec2.py.new ~/rikkei/cd/ec2.py' < scripts/deploy/ec2.py
printf 'restrict,command="/usr/bin/python3 -I /home/ubuntu/rikkei/cd/ec2.py" %s\n' "$(cat "$dir/key.pub")" |
  "${remote[@]}" 'umask 077; cat >> ~/.ssh/authorized_keys'
printf '%s %s\n' "$HOST" "$("${remote[@]}" 'cut -d " " -f 1,2 /etc/ssh/ssh_host_ed25519_key.pub')" > "$dir/known_hosts"
gh secret set RIKKEI_CD_HOST --body "$HOST"
gh secret set RIKKEI_CD_KNOWN_HOSTS < "$dir/known_hosts"
gh secret set RIKKEI_CD_SSH_KEY < "$dir/key"
```

Ba tên trên là GitHub Actions secrets. Nếu dùng secrets của environment, thêm `--env production` cho cả ba lệnh `gh secret set`. Khi thay khóa, bỏ đúng dòng chứa khóa cũ khỏi `authorized_keys` sau khi kiểm tra khóa mới. Không cho khóa này mở shell, chuyển tiếp cổng hay chép tệp. Bất kỳ lỗi nào khi cài đặt cũng cần kiểm tra và thu hồi khóa còn dư.

## Trong khi triển khai

1. Runner xác minh host key và chỉ gửi lệnh `deploy <sha> <run-id>`. EC2 kiểm tra repo, sự kiện push vào `test`, workflow, SHA, trạng thái job CD và kết quả bốn job bắt buộc qua API GitHub. Máy chủ kiểm tra lại SHA trước khi thay image. Nếu có push mới, lần chạy cũ dừng. GitHub và EC2 cùng ngăn chạy hai bản phát hành đồng thời.
2. EC2 clone đúng mã nguồn từ GitHub vào thư mục tạm. Frontend dùng `/api/v1` và `NEXT_PUBLIC_LMS_MOCK=portal`. Các dịch vụ Java dùng chung một bước Maven. Image được gắn tag theo SHA. Chỉ tạo lại container có image thay đổi.
3. Trước khi cập nhật, EC2 lưu override và bản sao PostgreSQL ở `~/rikkei/backups/cd-<run-id>-<thời điểm>/`. Lệnh `pg_restore -l` kiểm tra khả năng đọc danh mục bản sao. Thư mục sao lưu chứa thông tin nhạy cảm. Theo dõi dung lượng và lưu trữ bản sao theo chính sách nhóm.
4. Script cập nhật tuần tự từng dịch vụ, đợi healthcheck và làm mới Gateway nếu cần. Nginx, TLS, biến môi trường và các volume hiện có được giữ lại. Có thể gián đoạn ngắn lúc khởi động. Lần đầu chạy có thể thay cả 11 image ứng dụng.
5. Kiểm tra HTTPS với trang đăng nhập, tin tuyển dụng, LMS và cấu hình Google. Hai API quản trị doanh nghiệp phải từ chối khách chưa đăng nhập với 401 hoặc 403. Chỉ khi hoàn tất mới xuất dòng `Verified release` kèm SHA.

## Theo dõi và khôi phục

- Xem **Actions → CI Pipeline → Deploy production** của đúng commit. Nếu job bị bỏ qua, kiểm tra loại sự kiện, nhánh và kết quả CI. Nếu thiếu secret, cấu hình đủ ba giá trị trước khi chạy lại. Nếu job bị gián đoạn, kiểm tra container thực tế trước khi thử lại.
- Nếu không thể khởi động hoặc kiểm tra HTTP thất bại, script tự phục hồi cấu hình image trước đó, kiểm tra lại và báo job thất bại. Nếu khôi phục cũng lỗi, xem [quy trình vận hành thủ công](quy-trinh-deploy-rikkei-jobs.md). Không tự động ghi đè DB. Chỉ đưa migration tương thích với bản cũ vào quy trình tự động.
- Để khôi phục một thay đổi đã phát hành thành công, tạo PR revert vào `test` và chạy lại quy trình. Khi cần tắt CD khẩn cấp, thu hồi khóa SSH riêng trên EC2 và vô hiệu hóa quyền deploy của môi trường production.
- Chạy kiểm thử cô lập bằng `python -B -m unittest discover -s scripts/deploy -p 'test_ec2.py' -v`. Các kiểm thử này không kết nối máy chủ.
