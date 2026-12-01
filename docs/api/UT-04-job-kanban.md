# UT-04 — Kanban ứng viên theo JD

## Hành vi

HR mở bảng từ JD và xử lý ứng tuyển qua sáu cột Đã gửi, Sàng lọc, Phỏng vấn, Offer, Nhận việc, Không đạt. Đơn đã rút nằm riêng. Mỗi cột trả 30 thẻ đầu và Xem thêm; tìm tên/lọc điểm và số đếm áp dụng trên toàn bộ đơn của JD trước khi phân trang.

Kéo sai luật trả thẻ về vị trí cũ và hiện lý do. Gửi offer mở form UT-07, thành công mới chuyển cột. Chỉ ứng viên chấp nhận offer mới chuyển OFFER → HIRED; HR xác nhận đi làm sau đó. STAFF chọn công ty/JD và chỉ đọc các thông tin tuyển dụng.

Ngăn chi tiết không rời bảng, gồm hồ sơ/CV, vòng phỏng vấn, lịch, kết quả, offer và lịch sử. Các API nghiệp vụ vẫn do UT-02/06/07 xử lý.

## Điểm khớp

- Dùng kết quả tính gần nhất trong `company.match_scores`; không tạo snapshot điểm trên đơn.
- `null` là chưa có điểm, khác với 0. Hiện thời điểm tính và dấu cần cập nhật nếu cache đã phát hiện thay đổi.
- `matchStale=false` không bảo đảm hồ sơ chưa thay đổi từ lần tính trước; muốn đối chiếu dữ liệu hiện tại, dùng Cập nhật điểm toàn JD.
- Refresh theo batch tối đa 100 ứng viên, độc lập bộ lọc/thẻ đang hiển thị, có tiến độ và giữ điểm cũ khi lỗi.
- Matching không khả dụng không chặn tuyển dụng. Bộ lọc điểm khi thiếu dữ liệu phải báo lỗi rõ ràng, không âm thầm coi điểm không biết là 0.

## API

Các URL public có prefix `/api/v1`. Gateway ưu tiên board trước route company `/jobs/**`.

| Method | Path | Mục đích |
|---|---|---|
| GET | `/jobs/{id}/board` | Sáu cột, quyền HR sở hữu hoặc STAFF |
| POST | `/jobs/{id}/board/matches/refresh` | Một batch cập nhật điểm, cursor do server cấp |
| POST | `/recruitment/applications/{id}/transition` | Chuyển bước UT-02, chỉ HR |
| GET | `/recruitment/applications/{id}` | Chi tiết cho ngăn bên phải |

Board query: `q`, `minScore`, `maxScore`, `matchState=ALL|AVAILABLE|MISSING|STALE`, `limit` mặc định 30/tối đa 100. Xem thêm gửi `status` và `cursor`; mục đã rút gửi `status=WITHDRAWN`. Cursor phải khớp JD/bộ lọc/cột đang xem.

Response bổ sung `jobId`, `jobTitle`, `companyId`, `companyName`, `readOnly`, `withdrawnCount`, `matchDataAvailable`. Mỗi cột có `status/count/items/hasMore/nextCursor`; thẻ có `applicationId/candidateName/matchScore/matchComputedAt/matchStale/appliedAt/nextInterviewAt`.

API nội bộ bắt buộc service key và bearer role hợp lệ; không công khai key qua frontend:

- Company `POST /internal/jobs/{id}/match-scores`, `/match-scores/refresh`: `{userIds:[...]}` tối đa 100, trả `{items:[{userId,score,computedAt,stale}]}`.
- Recruitment `POST /internal/applications/members`: `{jobId,userIds}`, xác minh một lô ứng viên thực sự đã ứng tuyển.
- Profile `POST /internal/profiles/verified-skills/batch`: đọc điểm kỹ năng xác thực hàng loạt để matching không gọi từng ứng viên.

## Truy vấn và giới hạn

Phần board tại recruitment dùng projection metadata và aggregate lịch tiếp theo theo JD; không load detail/round/offer từng thẻ. Index `applications(job_id,status)` hỗ trợ truy cập bảng. Đếm 1–2 statement ở recruitment; ghi riêng SQL/HTTP của dịch vụ phụ thuộc.

Tên và điểm ghép theo các lô tối đa 100 userId sau khử trùng. Một JD có 1.000 ứng viên cần khoảng 10 request identity/matching theo lô, không phải 1.000 request theo ứng viên.

Lọc/count/phân trang ở application layer: O(N) metadata/JD. Response và DOM giới hạn 30/cột, nhưng backend vẫn đọc metadata toàn JD. Không có giới hạn cắt âm thầm làm mất đơn. Đây là phạm vi bản đầu, cần projection lọc trong SQL nếu benchmark JD lớn vượt yêu cầu vận hành.

## Kiểm chứng

Chỉ chạy test trên Testcontainers/database kiểm thử riêng; một số integration test của repo xóa dữ liệu giữa các ca.

Frontend dùng Chromium/Edge theo cấu hình Playwright. Script API thật nằm tại `scripts/ut04-api-smoke.ps1`; mặc định gateway kiểm chứng là `http://localhost:1880/api/v1`. Thêm `-ExerciseWorkflow` sẽ chuyển trạng thái một đơn demo thật, đặt lịch, ghi kết quả và gửi/nhận offer, nên dùng bản sao database riêng.

Kết quả ngày 01/12/2026 trên nhánh triển khai:

| Kiểm tra | Kết quả |
|---|---|
| Company / recruitment / gateway | 345 / 285 / 32 test qua |
| Profile | 197 test, 1 ca đã được đánh dấu bỏ qua từ trước |
| Playwright Edge | 46 ca qua: Kanban, đua phản hồi, phục hồi lỗi mạng, lịch, offer, khung vòng phỏng vấn |
| TypeScript / ESLint / production build | Qua; ESLint có 1 cảnh báo cấu hình commitlint có sẵn |
| API thật trên database sao chép riêng | 19 assertions cho quyền, chuyển bước, lịch, kết quả, offer, chấp nhận và xác nhận đi làm |
| Postman CLI | 6 assertions hợp đồng board qua |

[SQL thực đo](evidence/UT-04-sql.txt) từ `JobBoardSqlBudgetTest`:

| Số đơn | JDBC metadata | Batch identity | Batch matching | Thẻ trang đầu |
|---|---|---|---|---|
| 10 | 1 | 1 | 1 | 10 |
| 100 | 1 | 1 | 1 | 30 |
| 1.000 | 1 | 10 | 10 | 30 |

Phép đo trên mock các dịch vụ phụ thuộc để đếm chính xác truy vấn metadata tại recruitment. Khi chạy thật, mỗi batch matching còn đọc quyền/JD/cache ở company và gọi recruitment membership một lần (một SQL riêng cho mỗi batch); identity cũng có SQL riêng. Toàn chuỗi liên dịch vụ không được tuyên bố chỉ có một SQL. Không có truy vấn hay request riêng cho từng thẻ.

Ảnh [desktop](screenshots/UT-04/board-desktop.png), [tablet](screenshots/UT-04/board-tablet.png), [mobile](screenshots/UT-04/board-mobile.png) dùng fixture có nhãn dữ liệu kiểm thử. [Ngăn offer trên stack thật](screenshots/UT-04/board-live-offer.png) dùng database sao chép riêng.

Đã kiểm tra phản hồi trang cũ đến sau chuyển bước/refresh, lỗi mạng trước và sau khi server ghi, khóa gửi lại cho đến khi đọc trạng thái thật, chặn đổi tab khi thao tác chưa rõ kết quả, và ngăn kết quả matching cũ ghi đè cache sau sửa JD.

## Liên quan

[Thiết kế đã duyệt](../superpowers/specs/2026-12-01-ut04-job-kanban-design.md), [kế hoạch triển khai](../superpowers/plans/2026-12-01-ut04-job-kanban.md), [UT-02](UT-02-application-pipeline.md), [UT-06](UT-06-interview-scheduling.md), [UT-07](UT-07-offer-employment.md).
