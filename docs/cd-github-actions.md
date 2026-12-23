# Tự động triển khai từ test lên EC2

Luồng dưới đây áp dụng cho cụm Nginx Compose hiện tại. Không chạy song song với script Caddy trong hướng dẫn dựng máy mới.

1. PR chạy kiểm thử, không triển khai. Khi merge vào `test`, [CI Pipeline](../.github/workflows/ci.yml) kiểm tra lại commit bằng bốn job cho backend, frontend, mock và mã triển khai.
2. Job **Deploy production** trên GitHub chờ xác nhận từ EC2. Cứ khoảng 210 giây EC2 kiểm tra các lượt chạy đang hoạt động qua API công khai. Máy chỉ xử lý job push trên `test` thuộc đúng repo, workflow, SHA hiện tại và lần chạy, sau khi bốn job đạt. Không cần SSH key trong GitHub. Giữ quy định duyệt PR trên `test`.
3. EC2 khóa triển khai, lấy đúng commit, build lần lượt 9 image Java, web và Campus LMS (`mock`) nếu cây mã tương ứng đổi. Lần đầu chuyển toàn bộ image sang tag mới. Các lần sau sửa server sẽ build lại nhóm Java. Hạ tầng, khóa ứng dụng, HTTPS và volume PostgreSQL giữ nguyên.
4. Trước khi thay image, EC2 sao lưu Compose và PostgreSQL, kiểm tra danh mục dump, kiểm tra lại SHA và CI. Lần đầu chuyển ghi danh và điểm từ bộ nhớ dịch vụ cũ sang `~/rikkei/campus/enrollments.json`. Tránh ghi danh hoặc chấm điểm khi chuyển lần đầu. Các lần sau mount lại cùng thư mục. Phiên LMS, vé SSO và các bản ghi tạm của Meet, đợt thực tập vẫn ở bộ nhớ.
5. EC2 kiểm tra sức khỏe, các URL công khai, quyền truy cập và so sánh từng byte HTML/CSS/JS của LMS. Lỗi khi chuyển bản sẽ khôi phục cấu hình image cũ. Không tự ghi đè DB. Migration phải tương thích ngược. Khi rollback lần đầu, hệ thống tạo lại lượt đăng ký và điểm trên dịch vụ cũ, thời gian tạo có thể thay đổi.
6. GitHub đọc `/.well-known/rikkei-release` qua HTTPS và kiểm tra web, API, LMS độc lập. Đường dẫn chỉ trả trạng thái, SHA, ID và lần chạy. GitHub báo lỗi nếu EC2 không xác nhận hoặc nội dung LMS sai. Kiểm tra sau cùng từ GitHub không kích hoạt rollback lần hai.

## Vận hành

Cài một lần từ checkout đã kiểm tra trên máy EC2 bằng tài khoản ubuntu. Cần repo công khai, Python 3, Git, Docker Compose v2, systemd, curl, nginx đang mount cấu hình và thư mục ACME của cụm này, quyền sudo không tương tác và ít nhất 10 GiB trống. Cài lại khi thay mã bộ triển khai hoặc unit systemd. Không tự thực thi script cài đặt trong mỗi lần merge.

```bash
bash scripts/deploy/install-ec2.sh
systemctl list-timers rikkei-deploy.timer
sudo journalctl -u rikkei-deploy.service -n 80
curl -fsS https://rikkei-jobs.duckdns.org/.well-known/rikkei-release
```

Để tạm dừng lần triển khai tiếp theo, chạy `sudo systemctl disable --now rikkei-deploy.timer`. Kiểm tra dung lượng image và thư mục `~/rikkei/backups/cd-*` định kỳ. Giữ kín log và bản sao lưu. Nếu gặp lỗi, kiểm tra log, trạng thái container, dung lượng đĩa và giới hạn API GitHub. Chọn **Re-run failed jobs** trên lần chạy mới nhất của `test` sau khi xử lý nguyên nhân. Không chạy lại bản cũ nếu đã có commit mới hơn.

## Kiểm thử tại máy phát triển

```bash
python3 -m unittest discover -s scripts/deploy -p test_ec2.py -v
npm ci --prefix mock
npm test --prefix mock
```
