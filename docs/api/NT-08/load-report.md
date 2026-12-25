# NT-08 · Kiểm thử tải API tìm ứng viên

`GET /api/v1/jobs/{id}/candidates` qua gateway: 20 người dùng ảo (VU) chạy liên tục trong 60 giây trên 1.000 hồ sơ seed NT-16. Mỗi lượt chọn ngẫu nhiên 1 trong 10 JD seed, trang 1–5, `minScore` (trống / 0 / 30 / 50 / 70) và từ khoá (trống / "Nguyễn" / "Java" / "Linh" / "an"). Script: [`scripts/nt08/load-search.js`](../../../scripts/nt08/load-search.js).

## NT-08 và NT-16 · 24/12/2026

Chạy qua API Gateway trên Docker Desktop với 20 VU trong 60 giây mỗi lượt. Hai cấu hình dùng hai cơ sở dữ liệu thử nghiệm mới, mỗi bên có 1.000 hồ sơ, 10.124 điểm kỹ năng, 50 JD và 292 yêu cầu kỹ năng. Lượt đầu bắt đầu sau khi seed, chưa gửi yêu cầu tìm kiếm trước. Lượt thứ hai dùng lại cùng dịch vụ và dữ liệu. Mỗi tệp JSON có thêm một lần đăng nhập ngoài số lượt tìm trong bảng.

| Cấu hình | Tìm kiếm 200 | p50 (ms) | p95 (ms) | p99 (ms) | Lỗi HTTP | Trong đó 429 | Lượt sai kiểm tra |
|---|---:|---:|---:|---:|---:|---:|---:|
| [JVM cơ sở, ngay sau seed](x3-nt11-cold.json) | 1293 | 675.2 | 1763.2 | 9681.2 | 0 | 0 | 0 |
| [JVM cơ sở, chạy lại](x3-nt11-warm.json) | 2828 | 377.1 | 901.2 | 1455.2 | 0 | 0 | 0 |
| [JVM tối ưu khởi động, ngay sau seed](x3-nt16-cold.json) | 2942 | 262.5 | 952.3 | 4525.1 | 0 | 0 | 0 |
| [JVM tối ưu khởi động, chạy lại](x3-nt16-warm.json) | 5497 | 214.5 | 404.5 | 537.2 | 0 | 0 | 0 |

Cả hai cấu hình chạy cùng bản sửa truy vấn chỉ lấy điểm của kỹ năng xuất hiện trong JD. Mỗi JVM dùng Java 21, heap tối đa 192 MiB và 2 CPU hoạt động. Lượt tối ưu dùng thêm `-XX:TieredStopAtLevel=1 -XX:+UseSerialGC`. Số liệu này đo tác động của cấu hình JVM trên máy phát triển. Chưa tách được tác động riêng của truy vấn và chưa đo production. P95 dưới 1 giây vẫn có thể đi kèm một số yêu cầu đầu tiên rất chậm, thể hiện ở p99.

K6 phát tải từ một IP. [Cấu hình đo riêng](../../../scripts/nt08/compose.load.yaml) đặt hạn mức 10.000 yêu cầu/phút và tối đa 200 IP cho cả hai phép đo. Hạn mức mặc định của ứng dụng vẫn là 300 yêu cầu/phút/IP. Kiểm tra 429 riêng bằng `GatewayRateLimitIntegrationTest`. Kịch bản tính lỗi khi phản hồi khác 200, thiếu mảng kết quả hoặc lộ email, số điện thoại.

## NT-11 · Chạy lại ngày 22/12/2026

Chạy cùng [kịch bản k6](../../../scripts/nt08/load-search.js) hai lần liên tiếp trên một stack Docker riêng. Giữ nguyên 20 người dùng ảo, 60 giây, ngưỡng p95 dưới 1.000 ms và tỷ lệ lỗi bằng 0. Mỗi lượt có thêm một yêu cầu đăng nhập được tính vào tổng HTTP trong JSON. Bảng chỉ đếm các lượt tìm kiếm.

| Lượt | Tìm kiếm trả 200 | p50 | p95 | Lỗi HTTP | Lộ liên hệ | X3 |
|---|---:|---:|---:|---:|---:|---|
| [Ngay sau khi nạp seed](nt11-x3-cold.json) | 1.277/1.277 | 684,6 ms | 2.067 ms | 0 | 0 | Chưa đạt p95 |
| [Chạy lại trên cùng dữ liệu](nt11-x3-warm.json) | 2.850/2.850 | 361,8 ms | 804,2 ms | 0 | 0 | Đạt |

Cả hai lượt đều trả danh sách hợp lệ. So với 30 lỗi trên 666 lượt tìm ngày 09/12, lần này không có lỗi HTTP. Chỉ lượt thứ hai đạt cả hai ngưỡng. Cần theo dõi thời gian khởi tạo chỉ mục và tính điểm khi hệ thống vừa khởi động. Đo đạc trên máy phát triển chưa đủ để kết luận về hiệu năng môi trường triển khai.

Dùng JAR Java 21 vừa build từ mã NT-11, PostgreSQL 16, Redis, RabbitMQ, MailHog, mock, gateway, identity, profile, company và recruitment. Docker có 3,5 GiB RAM, mỗi JVM dùng tối đa 192 MiB heap và 2 CPU hoạt động. K6 gọi gateway qua mạng Docker nội bộ. Seed NT-16 có 1.000 hồ sơ công khai, 10.124 điểm kỹ năng, 50 JD và 292 yêu cầu kỹ năng. Để tái hiện, chạy lệnh k6 ở cuối tài liệu hai lần sau khi nạp seed vào cơ sở dữ liệu thử nghiệm riêng.

## Kết quả (2026-12-04)

| Chỉ số | **20 VU** (lượt chính) | 5 VU (so sánh) |
|---|---|---|
| Số request | 463 | 222 |
| Thông lượng | 7 req/s | 3,6 req/s |
| Trung vị | 1.874 ms | 937 ms |
| p90 | 6.836 ms | 2.942 ms |
| **p95** | **7.481 ms** | 3.873 ms |
| p99 | 9.102 ms | 6.736 ms |
| Lớn nhất | 10.868 ms | 7.743 ms |
| **Số request lỗi** | **31 (6,7%)**, đều là 503 | 3 (1,4%) |
| Có email/SĐT trong phản hồi | 0 / 463 | 0 / 222 |

Số liệu gốc: [load-summary-20vu.json](load-summary-20vu.json), [load-summary-5vu.json](load-summary-5vu.json).

**Mục tiêu** (p95 < 1 giây, 0 lỗi): **không đạt** trên máy đo này. Lý do ở dưới.

## Kết quả chạy lại ngày 2026-12-09

Source gốc `9e37aa5`, kèm sửa trùng Flyway company `V11` thành `V13` cho metadata thực tập. Backend đã build lại toàn bộ. Docker được cấp khoảng 3,5 GiB RAM; mỗi service dùng heap 192 MB, metaspace tối đa 192 MB và 2 CPU hoạt động theo `JAVA_TOOL_OPTIONS`. Chạy identity, profile, company, recruitment và gateway cùng hạ tầng, dùng sẵn 1.000 ứng viên NT-16. Các service assessment, learning, ai và internship tắt trong lúc đo.

| Chỉ số | 20 VU, 60 giây | 5 VU, 60 giây |
|---|---|---|
| Lượt tìm kiếm | 666 | 812 |
| Tổng HTTP request gồm đăng nhập | 667 | 813 |
| Thông lượng HTTP | 10,9 req/s | 13,3 req/s |
| Trung vị | 1.369,6 ms | 293,0 ms |
| p90 | 4.357,2 ms | 787,3 ms |
| p95 | **5.561,3 ms** | **1.009,3 ms** |
| p99 | 7.407,5 ms | 1.406,4 ms |
| Lớn nhất | 8.405,4 ms | 1.910,4 ms |
| Lượt tìm lỗi | **30/666 (4,5%)** | 0/812 |
| Phát hiện liên hệ trong phản hồi thành công | 0 | 0 |
| Kết quả ngưỡng p95 < 1 giây và 0 lỗi | Không đạt, k6 exit 99 | Không đạt p95, k6 exit 99 |

Số liệu gốc: [20 VU](load-summary-20vu-2026-12-09.json), [5 VU](load-summary-5vu-2026-12-09.json). Trường `requests` của summary gồm một request đăng nhập; số lượt tìm được tính từ tổng pass/fail của check `status 200`. Kiểm tra liên hệ bỏ qua response khác 200 nên kết luận về liên hệ áp dụng cho phản hồi thành công.

Log company vẫn có timeout ở `POST /internal/invitations/invitability`. Đo trực tiếp endpoint này sau lượt tải: 20 ứng viên **598 ms**, 1.000 ứng viên **7.078 ms**, cả hai trả 200 đủ số người yêu cầu. Lượt 1.000 người vượt timeout 5 giây từ company. [Kết quả đo quyền mời](invitability-results-2026-12-09.json)

20 VU chạy trước 5 VU trên cùng stack. Hai lượt chịu ảnh hưởng bộ đệm, tài nguyên máy và cấu hình JVM giới hạn. Chưa có lượt đo đủ mọi service trên môi trường có cấu hình tương đương production. BUG-11 và BUG-12 tiếp tục mở.

## Phân tích

Phần phân tích dưới đây thuộc lượt đo 2026-12-04.

1. **Mọi lỗi đều do hỏi quyền mời ở recruitment bị timeout.** Log company có 31 dòng `Không hỏi được quyền mời ở recruitment-service… Request timed out`, trùng với 31 lỗi k6.
   - Lúc chịu tải, `POST /internal/invitations/invitability` của recruitment (20 người/lần) mất trung vị 2,8 giây, p95 5,1 giây, lớn nhất 6,8 giây. Timeout phía company là 5 giây.
   - recruitment tra quyền mời **từng người một** (5 truy vấn mỗi ứng viên, khoảng 100 truy vấn cho một trang 20 người): [BUG-12](../../bugs.md#bug-12).
   - Chỉ một lần hỏi lỗi là company trả 503 cho cả trang tìm kiếm, dù danh sách ứng viên đã có: [BUG-11](../../bugs.md#bug-11).
2. **Phần của company không phải nút thắt.** Đo tuần tự trên cùng máy, ở NT-16, được trung bình 400 ms, p95 647 ms ([bench-sau.md](../NT-16/bench-sau.md)). Ở NT-08, phần lớn thời gian của một request nằm ở lượt hỏi recruitment.
3. **Máy đo bị thiếu tài nguyên.** Kết quả tuyệt đối vì thế xấu hơn môi trường thật nhiều:
   - Docker Desktop chỉ được 3,5 GB RAM, nên phải tắt assessment, learning, ai, internship mới chạy đủ identity, profile, company, recruitment, gateway.
   - Máy chủ còn 0,4 / 7,3 GB RAM trống trong lúc đo, vì IDE, trình duyệt… cũng đang chạy.
   - Riêng health check của các service đã có lúc mất 1–7 giây.
4. **Không lộ liên hệ khi chịu tải.** Check của k6 quét khoá JSON và các trường chữ của mọi thẻ: 0 vi phạm.

## Đề xuất tại thời điểm đo ban đầu

- Sửa BUG-12 (gom truy vấn theo danh sách người) và BUG-11 (lỗi hỏi quyền mời thì vẫn trả danh sách, chỉ tắt nút "Mời"), rồi đo lại.
- Đo lại trên máy có Docker từ 6 GB RAM trở lên, chạy đủ stack, không có ứng dụng nặng khác. Ghi kết quả thêm thành một cột trong bảng trên.

## Môi trường đo

- Máy: AMD Ryzen 5 5500U (12 luồng), 7,3 GB RAM, Windows 11. Docker Desktop: 12 CPU, 3,5 GB RAM.
- Stack: `docker compose` (profile `dev`). Service đang chạy: postgres, redis, rabbitmq, mailhog, mock, identity, profile, company, recruitment, api-gateway. Image build từ nhánh `feature/NT-08-kiem-thu-xuyen-suot-bao-mat`.
- Dữ liệu: `scripts/nt16/seed.sql` (1.000 ứng viên công khai, 50 JD của công ty A).
- k6: image `grafana/k6:latest`, gọi gateway qua `host.docker.internal:8080`.

## Chạy lại

Dùng Docker Compose 2.24.4+ trên môi trường thử nghiệm trống. Tệp bổ sung chỉ dùng khi đo tải local. Để đo JVM cơ sở, bỏ hai tùy chọn `-XX:TieredStopAtLevel=1` và `-XX:+UseSerialGC` trong bản sao tệp bổ sung. Chạy lệnh k6 hai lần và lưu tệp kết quả sau từng lần.

```sh
docker compose -f compose.yaml -f scripts/nt08/compose.load.yaml up -d --build --wait api-gateway
docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/seed.sql
docker run --rm -i --add-host=host.docker.internal:host-gateway -v "$PWD/scripts/nt08:/nt08" \
  -e API=http://host.docker.internal:8080/api/v1 grafana/k6 run /nt08/load-search.js
# 5 VU: thêm -e VUS=5; thời gian: -e DURATION=120s
```

Lệnh ghi `scripts/nt08/load-summary.json` (đã có trong `.gitignore`, không commit). Muốn giữ số liệu thì chép vào thư mục này.
