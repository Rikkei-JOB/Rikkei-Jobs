# Dữ liệu mẫu Rikkei Jobs — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cung cấp 1.000 hồ sơ có thể đăng nhập và xuất CV, dữ liệu nghiệp vụ liên kết trong 12 tháng, cùng các bản sao kịch bản có thể khôi phục độc lập trên EC2.

**Architecture:** Một CLI tạo danh mục ổn định, ghi lịch sử qua SQL, gọi service cho các bước nghiệp vụ và ghi nhận quyền sở hữu. Bộ chung tham gia tìm kiếm và báo cáo theo quyền hiện có. Bản sao của tester được tạo tạm theo từng lần chạy trên cùng máy, kiểm tra độc lập trước khi mở.

**Tech Stack:** Node.js 24, Java 21, Spring Boot, PostgreSQL 16, Flyway, Express, Next.js, Playwright, Docker Compose, GitHub Actions.

**Spec:** [Thiết kế đã duyệt, gồm 10A và 11B](../specs/2026-12-29-sample-data-design.md) tại `af691bf5`, đối chiếu `origin/test` tại `25d37491`. Đây là kế hoạch, chưa có thay đổi ứng dụng hay dữ liệu server.

## Global Constraints

- Node.js 24, Java 21, Java thụt 4 khoảng trắng, TypeScript/TSX thụt 2. Dùng đường dẫn tính từ gốc repo trừ khi có chỉ định khác.
- Chạy theo yêu cầu qua cùng CLI và workflow **Manage Sample Data**. Sáu lệnh `seed`, `update`, `reset`, `clean`, `verify`, `status`. Mặc định xem trước, không tự chạy khi deploy.
- Local mặc định gọn, EC2/demo/staging đầy đủ. Giữ cùng phiên bản và mốc ngày Asia/Ho_Chi_Minh trong 12 tháng lịch, kèm lịch sắp tới.
- 10A hiển thị chung theo quyền. 11B tách các lần chạy ngay trên EC2, không thêm máy. Không tự đổi sang dữ liệu chung nếu bản sao không khởi động được.
- Chỉ tạo dữ liệu hư cấu. Giữ nguyên dữ liệu team, sáu tài khoản LMS cũ và quyền admin. Khi không xác định được nguồn gốc thì chặn thay đổi. Không gửi ra ngoài, không ghi bí mật vào Git hay báo cáo.
- Mọi lần nghiệm thu có ghi dữ liệu trong kế hoạch đều ở môi trường thử riêng. Việc nạp EC2 thật là thao tác vận hành sau khi nghiệm thu.

## Review Focus

- A4/A7 — Team vừa tạo đơn tham chiếu hồ sơ mẫu sau preview. Phải dừng trước khi xóa.
- A5/B1 — Mất phản hồi hoặc mock khởi động lại. Không sinh bản ghi trùng hay làm mất điểm Campus.
- B3/B5 — Thư nhắc chạy muộn và CV đổi sau khi nộp. Kiểm soát người nhận và giữ nguyên bản chụp.
- C2/C4 — Hai tester dùng cùng kịch bản, A reset khi B đang trả lời. B tiếp tục, phiên cũ của A hết hiệu lực và tổng chung không đổi.
- C5/C6 — Deploy, CLI và workflow cạnh tranh hoặc sai đích. Chỉ tiến trình có đúng quyền và khóa được ghi.

---

## Lộ trình 24 đầu việc

| Thứ tự | Kế hoạch chi tiết | Phụ thuộc và kết quả bàn giao |
|---|---|---|
| 1 | [A · CLI và an toàn dữ liệu](2026-12-29-sample-data-a-core.md) · 7 task | Độc lập. Chạy đủ vòng đời với PostgreSQL tạm, phát hiện xung đột, sao lưu và thử phục hồi. |
| 2 | [B · Bộ dùng chung và kịch bản](2026-12-29-sample-data-b-shared.md) · 10 task | Sau A7. Đăng nhập, CV, nghiệp vụ, tìm kiếm và báo cáo chạy trên stack dùng một lần. |
| 3 | [C · Bản sao, CLI và GitHub Actions](2026-12-29-sample-data-c-runs.md) · 7 task | Sau B10. Chứng minh 11B với hai tester, khóa deploy, đối chiếu CLI và workflow, bàn giao runbook. |

Bắt đầu ở A1. Mỗi task có tệp, giao diện, kiểm thử thất bại trước khi viết mã, kết quả mong đợi và commit. Chỉ chuyển phần khi đạt điều kiện bàn giao. Mở PR theo từng phần từ nhánh `test` đã nhận phần trước, đích PR là `test`. Dùng mã công việc được cấp, kế hoạch dùng NT-09 theo nhánh hạ tầng hiện tại. Khi có graph.json thì truy vấn trước, cập nhật Graphify sau sửa source cùng phạm vi. Chụp desktop/tablet/mobile khi sửa UI.

## Ví dụ thao tác dự kiến

Các lệnh dưới đây minh họa hợp đồng CLI sau khi đã triển khai C5. Mặc định là xem trước. Trình điều phối lấy danh tính người dùng từ máy hoặc workflow. Không nhập tên người khác để thay đổi chủ bản sao.

```bash
bash scripts/sample-data/ops/execute.sh status --env=local
bash scripts/sample-data/ops/execute.sh seed --env=local --size=full --group=all
bash scripts/sample-data/ops/execute.sh seed --env=local --scope=run --scenario=UT-OFFER-01 --requestId=tester-01-001
bash scripts/sample-data/ops/execute.sh reset --env=local --scope=run --runId="$RUN_ID"
```

Chỉ khi áp dụng bằng `--apply` mới tạo bản sao và trả về `runId`. Giá trị `RUN_ID` trong ví dụ cuối lấy từ lần tạo thành công. Mã yêu cầu gửi lại cho cùng người và cùng nội dung phải trỏ tới đúng một bản sao.

## Phân bổ dùng chung cho A2 và B10

Số trong mỗi ô lần lượt là **demo / testing / bulk**. Phân bổ chi tiết là đề xuất triển khai để chạy từng nhóm riêng vẫn có đủ người, công ty và tin. Tổng theo thiết kế, kiểm bằng registry. Bản sao tạm và dữ liệu có sẵn không tính vào chỉ tiêu.

| Đối tượng | Gọn | Tổng | Đầy đủ | Tổng |
|---|---:|---:|---:|---:|
| Ứng viên, hồ sơ và CV, mỗi loại | 10 / 30 / 60 | 100 | 50 / 150 / 800 | 1.000 |
| Doanh nghiệp | 1 / 2 / 2 | 5 | 3 / 5 / 12 | 20 |
| HR | 2 / 4 / 4 | 10 | 6 / 10 / 24 | 40 |
| Tin | 6 / 12 / 12 | 30 | 20 / 40 / 90 | 150 |
| Đơn | 15 / 35 / 50 | 100 | 80 / 220 / 500 | 800 |
| Lịch phỏng vấn | 4 / 10 / 6 | 20 | 20 / 70 / 110 | 200 |
| Mentor | 1 / 2 / 2 | 5 | 3 / 5 / 7 | 15 |
| Khóa học | 2 / 4 / 4 | 10 | 5 / 10 / 15 | 30 |

Thêm 1 cán bộ chung mỗi bộ. Không sao chép admin. Tổng tài khoản mới gọn 116, đầy đủ 1.056. Nhãn trình độ bản đầy đủ theo thứ tự sinh viên, thực tập sinh, fresher, junior, middle, senior là 300/200/250/150/80/20. Bản gọn lấy 1/10 từng mức. Mỗi nhóm có người chưa nộp đơn, người nộp nhiều tin, hồ sơ thiếu mục, hồ sơ công khai và riêng tư. Tách nhãn kịch bản khỏi trường nghiệp vụ khi schema không hỗ trợ.

## Mốc kiểm chứng

| Tiêu chí thiết kế §8 | Bằng chứng phải có | Nơi kiểm |
|---|---|---|
| 1. Quy mô, lịch và liên kết | Hai cấu hình, 12 tháng, đủ 7 trạng thái đơn và 5 offer, không mồ côi | A2, B4–B10 |
| 2. Đăng nhập, CV và tích hợp | Tất cả tài khoản mới, sáu tài khoản cũ, từng PDF, kiểm quyền và không có đích gửi thật | B1–B5, B10 |
| 3. Tái chạy | Thứ tự nhóm, timeout, cạnh tranh, dry-run đối chiếu apply | A2, A5, A7, C1, C5 |
| 4. Bảo toàn | Dữ liệu ngoài registry, khôi phục thử DB, tệp, Campus, liên kết chéo | A3–A7, B1, C4 |
| 5. Vận hành | Cùng tham số cho cùng kết quả và mã thoát. Đo chi phí, bằng chứng lỗi | A1, C2, C5–C7 |
| 6. Hai tester | A reset rồi clean, B tiếp tục, phiên cũ bị chặn | C1–C4, C7 |
| 7. Tìm kiếm hỗn hợp | Hồ sơ đủ quyền từ hai nguồn, báo cáo không tính bản sao tạm | B6, B10, C7 |

## Kiểm tra trước khi bàn giao

- [ ] Chuẩn bị JDK 21, Node.js 24, Docker, Bash và các gói bằng `npm ci --prefix mock`, `npm ci --prefix web`, `npm ci --prefix scripts/sample-data` sau A1. Từ web chạy `npx playwright install chromium`.
- [ ] Chạy `npm test --prefix scripts/sample-data`, `npm test --prefix mock`, `mvn -f server/pom.xml clean test`. Chỉ tính đạt khi các test liên quan chạy thật. Tách suite live khỏi unit test mặc định.
- [ ] Chạy `npm run type-check --prefix web`, `npm run lint --prefix web`, `npm run build --prefix web` và các kiểm thử trình duyệt trong B2, B10, C7.
- [ ] Lưu báo cáo C7 ở cả hai quy mô. Dừng khi có liên kết lạ, mất dữ liệu, gửi ra ngoài, không đủ tài nguyên, chứng cứ chưa đủ hoặc kiểm thử thất bại.
- [ ] Đối chiếu cấu hình EC2 thực tế trong lần vận hành riêng. Kiểm tra phiên bản, cờ bật, DNS/TLS, tài nguyên, quyền, Campus, tệp, MailHog, tuyến mạng và diễn tập backup. Chạy status, verify, seed xem trước, đối chiếu số lượng trước khi áp dụng. Không dùng `scripts/nt16/seed.sql` để thay bộ này vì script đó phục vụ đo hiệu năng riêng.
