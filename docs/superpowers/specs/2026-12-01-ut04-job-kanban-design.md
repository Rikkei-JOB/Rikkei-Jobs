# UT-04 — Kanban tuyển dụng theo JD

Trạng thái: bản thiết kế chờ duyệt cuối. Các quyết định sản phẩm bên dưới đã được chốt trong chat; các lựa chọn triển khai được ghi rõ là đề xuất kỹ thuật.

## Mục tiêu và phạm vi

HR quản lý các đơn của một JD trên Kanban, mở chi tiết và thực hiện tuyển dụng ngay trên bảng. Tái sử dụng nghiệp vụ, quyền và API UT-02, UT-06, UT-07; không tạo một quy trình tuyển dụng thứ hai.

Bao gồm migration, backend, frontend, test, SQL log và tài liệu. PR có base `test`, tiêu đề bắt đầu `[UT-04]`.

Không bao gồm thay đổi thuật toán matching, tự sắp thứ tự thẻ trong cột, realtime/WebSocket hoặc quyền sửa cho STAFF.

## Quyết định đã chốt

- Sáu cột: SUBMITTED/Đã gửi, SCREENING/Sàng lọc, INTERVIEW/Phỏng vấn, OFFER/Offer, HIRED/Nhận việc, REJECTED/Không đạt. Luôn hiện cả cột rỗng.
- WITHDRAWN ở mục riêng “Đã rút (n)”, không tính vào sáu cột; chỉ đọc chi tiết và lịch sử, không kéo thả.
- Điểm là kết quả tính gần nhất, có ngày tính và trạng thái cần cập nhật. Chưa có điểm khác với điểm 0. Có nút chủ động cập nhật theo dữ liệu hiện tại.
- Điểm không phải điều kiện bắt buộc để chuyển bước, đặt lịch hoặc gửi offer.
- Board đọc điểm theo lô, không gọi matching cho từng thẻ. Matching lỗi không làm mất bảng hoặc chặn các nghiệp vụ độc lập.
- Đếm 1–2 SQL đối với phần đọc board tại recruitment-service. Request/truy vấn ở các service phụ thuộc được thống kê riêng, không che giấu trong số liệu PR.
- Mỗi cột tải 30 thẻ đầu, có “Xem thêm”; số đếm là tổng theo bộ lọc trên toàn JD. Tìm tên/lọc điểm chạy trước phân trang.
- Ngày nộp mới nhất trước, khóa phụ applicationId để ổn định thứ tự.
- Kéo SUBMITTED → SCREENING, SCREENING → INTERVIEW và các bước REJECTED hợp lệ: optimistic update, dùng luật UT-02; lỗi thì hoàn tác.
- Kéo INTERVIEW → OFFER mở form gửi offer UT-07. Thẻ ở cột cũ tới khi nghiệp vụ thành công; huỷ form không thay đổi đơn.
- Đính chính so với đề xuất trong chat: UT-07 chuyển OFFER → HIRED khi ứng viên chấp nhận offer. HR không được kéo qua bước này; kéo sai luật thì hoàn tác và giải thích cần chờ ứng viên phản hồi. Xác nhận đi làm của HR chỉ có trong ngăn chi tiết của thẻ đã HIRED và offer ACCEPTED. Điều chỉnh này cần duyệt cuối cùng với tài liệu.
- SUBMITTED → OFFER và các bước sai luật khác vẫn gọi transition để nhận lỗi có thẩm quyền từ backend, sau đó hoàn tác và hiện lý do.
- STAFF chọn công ty → JD → board chỉ đọc; không kéo thả, không hiện thao tác ghi.

## Các hướng đã cân nhắc

1. Tính lại điểm từng ứng viên mỗi lần mở bảng: bỏ vì N+1 request và phụ thuộc latency của profile/matching.
2. Snapshot điểm tại lúc nộp: ổn định nhưng thêm ngữ nghĩa và dữ liệu mới, không phản ánh cập nhật hiện tại. Không chọn.
3. Đọc điểm gần nhất theo lô, cập nhật chủ động: được chọn. Tái sử dụng cache matching, hiển thị rõ độ mới và không có điểm.

## Bố cục đề xuất

- Đầu trang: điều hướng JD, tên JD, công ty, tổng số đơn.
- Thanh công cụ: tìm tên, khoảng điểm 0–100, trạng thái điểm (tất cả/có điểm/chưa có điểm/cần cập nhật), nút cập nhật điểm, “Đã rút (n)”.
- Hiện nhãn “Điểm tính gần nhất”; không diễn đạt như điểm realtime.
- `matchStale` chỉ phản ánh thay đổi đã được hệ thống phát hiện (ví dụ yêu cầu kỹ năng JD đã đổi). `false` không bảo đảm hồ sơ chưa đổi kể từ lần tính; ngày tính luôn được cung cấp. Muốn xác nhận theo hồ sơ hiện tại phải dùng cập nhật chủ động.
- Mỗi cột có tên, tổng số theo bộ lọc, danh sách thẻ và nút Xem thêm. Có nhãn “Đang hiển thị 30/120” khi cần.
- Thẻ: tên ứng viên, điểm hoặc “Chưa có điểm”, ngày nộp, lịch phỏng vấn xác nhận tiếp theo nếu có. Không tải CV/thư giới thiệu/vòng/offer cho từng thẻ.
- Ngăn bên phải mở khi bấm thẻ, trên mobile là toàn màn hình. URL giữ applicationId đang mở để F5/back hoạt động và ngăn luôn thuộc đúng JD.
- Ngăn có các mục Hồ sơ, Phỏng vấn, Offer, Lịch sử; dùng lại các phần nội dung hiện tại, không nhúng cả trang có header/layout vào ngăn.
- Form lịch và kết quả dùng lại component đã thu gọn ở task trước. Các hộp thoại mở trong ngăn phải quản lý focus, lớp phủ và cuộn đúng.
- STAFF được đọc vòng, lịch, kết quả và offer; không có nút ghi hoặc quyền API ghi. Cần mở rộng DTO chi tiết hiện tại để trả các dữ liệu này cho STAFF sau kiểm quyền, vì hiện lịch/offer chỉ trả cho HR.
- Kéo thả hỗ trợ chuột/cảm ứng/bàn phím; có thao tác “Chuyển bước” trên thẻ/ngăn làm lựa chọn tương đương cho người không kéo thả.

## Dữ liệu và truy vấn — đề xuất kỹ thuật

- Recruitment dùng projection metadata (SQL/JDBC, không gọi detail/mapper theo từng đơn) và aggregate lịch xác nhận tiếp theo trong một truy vấn, thêm index `applications(job_id,status)`. Mốc lịch tiếp theo là `MIN(start_at)` của lịch SCHEDULED trong tương lai, loại lịch huỷ; giới hạn tập ứng tuyển theo JD trước khi aggregate/join lịch, tránh quét lịch toàn hệ thống.
- Khử trùng userId, lấy tên qua identity batch và cache điểm qua company batch rồi ghép theo ID. Identity hiện giới hạn 100 ID/request, nên phải chia lô tối đa 100; 1.000 ứng viên có thể cần 10 request batch, không phải 1.000 request riêng. Thống kê số request/SQL này riêng trong PR.
- Lọc tên không phân biệt hoa thường/dấu, lọc điểm/trạng thái điểm, tính count rồi cắt 30 thẻ/cột trong bộ nhớ. “Xem thêm” không chỉ lọc trên trang đầu. Không thêm bảng sao chép điểm/tên hoặc JOIN chéo schema service.
- Giới hạn được chấp nhận cho đề xuất kỹ thuật này: O(N) metadata và các request batch theo số ứng viên của JD, dù response chỉ trả một trang/cột. Phân trang giảm dữ liệu trả ra và DOM, chưa giảm tập metadata cần đọc ở backend. Với JD lớn vượt kết quả benchmark cần chuyển sang projection có thể tìm/lọc trong SQL; không giấu giới hạn này bằng một mốc cắt làm mất đơn.
- Kiểm quyền JD và gọi phụ thuộc trước/ngoài transaction đọc dài; không giữ connection/transaction recruitment trong lúc chờ mạng.

### Recruitment

- Migration mới tạo index `applications(job_id, status)`; không sửa migration đã chạy.
- Board dùng projection chỉ đọc gồm applicationId, userId, status, appliedAt và nextInterviewAt. Không gọi service chi tiết theo từng đơn hoặc hydrate quan hệ vòng bằng lazy loading.
- Một truy vấn lấy metadata toàn JD; lịch tiếp theo lấy từ phép JOIN với tập tổng hợp theo applicationId trên rounds → schedules → slots: MIN(start_at), chỉ lịch SCHEDULED còn ở tương lai, bỏ lịch đã huỷ.
- Nhóm/lọc/phân trang ở application layer sau bước ghép dữ liệu batch. Như vậy không lọc điểm/tên chỉ trên 30 bản ghi đầu và không phải JOIN trực tiếp schema của service khác.
- Số count, items và withdrawnCount được tính từ cùng một tập dữ liệu sau lọc. Không thêm sáu truy vấn count/list theo cột.
- Bản đầu vẫn đọc O(N) metadata nhẹ ở backend cho một JD; FE chỉ nhận tối đa 30 thẻ/cột mỗi lượt. Đây là lựa chọn đơn giản để đáp ứng lọc tên/điểm liên service và 1–2 SQL local, không cam kết pagination giới hạn số hàng DB đọc.
- Ghi rõ giới hạn này trong PR; đo trên dữ liệu kiểm thử 1.000 đơn/JD. Nếu có yêu cầu hàng chục nghìn đơn/JD hoặc SLA cụ thể, cần thiết kế projection tìm kiếm/phân trang trong DB riêng thay vì giấu việc quét toàn JD.

### Tên ứng viên và điểm

- Tên lấy qua IdentityCandidateClient.getBatch; endpoint nội bộ phải dùng truy vấn IN theo lô, không lặp get từng người. Khi tên không tải được, trả lỗi rõ ràng cho board để không cho kết quả tìm tên thiếu dữ liệu trông như chính xác.
- Tái sử dụng `company.match_scores(job_id, user_id)` với score, stale, computed_at. Không tạo bảng/cột điểm trùng tại recruitment.
- Thêm API nội bộ đọc cache theo JD và tập userId. Chỉ trả metadata cần cho board; kiểm service key, giới hạn kích thước batch, không mở API lộ cache cho client công khai.
- Phân biệt score=null với score=0. Khi đọc matching thất bại: giữ bảng ở chế độ không lọc điểm với cảnh báo; nếu người dùng đã lọc điểm, báo chưa thể áp dụng bộ lọc và cho thử lại, không tự coi tất cả là chưa có điểm.
- `stale` hiện có đánh dấu khi yêu cầu kỹ năng JD đổi. Không khẳng định tự phát hiện mọi thay đổi hồ sơ: API cache chỉ biết lần tính gần nhất. Luôn có computedAt; chỉ sau refresh mới xác nhận điểm được tính theo dữ liệu hiện tại.

### Cập nhật điểm

- Nút cập nhật dành cho HR sở hữu JD và STAFF được xem JD; STAFF vẫn không được ghi nghiệp vụ tuyển dụng.
- Thêm API batch tính lại ở company-service, tái sử dụng MatchCalculator và cache hiện có. Bổ sung đọc điểm kỹ năng xác thực theo lô ở profile-service nếu chưa có.
- Xác minh quyền JD một lần và xác minh tập ứng viên đã ứng tuyển bằng batch; không gọi hasApplied/getOrCompute/verifiedScores riêng cho từng ứng viên.
- Tính và upsert cache theo lô; không giữ transaction recruitment mở trong lúc gọi mạng.
- Lưu đầy đủ `detail`/inputs tương thích cache MatchServiceImpl hiện tại cùng score/stale/computedAt, không chỉ lưu số điểm. Dùng SQL batch upsert thật; kiểm log để tránh JPA merge phát sinh SELECT cho từng ứng viên.
- Xử lý theo batch giới hạn (đề xuất 100 ứng viên/lượt); FE thực hiện tuần tự qua một lần bấm với tiến độ, không tạo worker/queue mới. Request tiếp tục phải kiểm quyền và chỉ cho ứng viên thực sự thuộc JD.
- Refresh không phụ thuộc bộ lọc hiện tại: xử lý tất cả ứng viên của JD, có thể khử trùng userId nếu một ứng viên có nhiều lần nộp.
- Backend cấp cursor danh sách applicantId/userId cần refresh của chính JD; FE không lấy danh sách này từ 30 thẻ đang hiển thị. Mỗi batch tiếp tục theo cursor có phạm vi JD và được kiểm quyền lại.
- Nếu JD đổi trong lúc tính hoặc cache đã có kết quả mới hơn, không ghi đè bằng kết quả cũ rồi đánh dấu fresh. Kiểm mốc phiên bản/dữ liệu vào của JD khi ghi và điều kiện thời điểm tính trong batch upsert; batch xung đột giữ cache hiện hành, báo cần tính lại. Không tuyên bố snapshot nguyên tử giữa các service.
- Lỗi cục bộ giữ điểm cũ và thông báo số ứng viên chưa cập nhật; không ghi đè bằng 0/null. Sau hoàn tất tải lại board và áp dụng lại bộ lọc.
- Khi huỷ tiến độ, các batch đã hoàn tất vẫn có hiệu lực; không hứa rollback toàn bộ refresh. Không cần tiến trình nền mới cho task này.

## API board

URL public được chọn là `GET /api/v1/jobs/{id}/board` đúng yêu cầu task. Gateway thêm route cụ thể ưu tiên trước `/jobs/**`, rewrite tới service route `/recruitment/jobs/{id}/board`. Một controller nghiệp vụ tại recruitment-service; không nhân đôi endpoint xử lý.

```json
{
  "jobId": "uuid",
  "readOnly": false,
  "withdrawnCount": 2,
  "matchDataAvailable": true,
  "columns": [{
    "status": "SUBMITTED",
    "count": 120,
    "hasMore": true,
    "nextCursor": "opaque-cursor",
    "items": [{
      "applicationId": "uuid",
      "candidateName": "Nguyễn Văn An",
      "matchScore": 78,
      "matchComputedAt": "2026-12-01T02:00:00Z",
      "matchStale": false,
      "appliedAt": "2026-12-01T01:00:00Z",
      "nextInterviewAt": null
    }]
  }]
}
```

- Query: `q`, `minScore`, `maxScore`, `matchState`, `limit` (mặc định 30, tối đa 100).
- Mở lần đầu trả cả sáu cột; Xem thêm gửi `status` + `cursor`, trả riêng cột được yêu cầu để FE ghép theo status/applicationId.
- WITHDRAWN dùng cùng endpoint với `status=WITHDRAWN`, trả danh sách riêng; dữ liệu này không chèn vào sáu cột.
- Cursor theo `(createdAt,id)`; cursor/bộ lọc sai trả 400. Đổi JD hoặc bộ lọc phải reset cursor và request cũ.
- Luôn kiểm quyền JD kể cả JD chưa có đơn. HR chỉ công ty sở hữu; STAFF có quyền đọc; CANDIDATE/MENTOR bị từ chối. Quyền không phụ thuộc companyId do FE gửi.
- Các API ghi tiếp tục là UT-02/06/07; không thêm đường vòng chuyển thẳng OFFER/HIRED.

## Trạng thái FE và xung đột

- Dùng query key gồm viewer/token, JD, bộ lọc và cột/cursor; không tái sử dụng dữ liệu giữa phiên/tài khoản.
- Mỗi thẻ chỉ có một mutation đang chạy; khóa thao tác lặp trên thẻ đó.
- Chuyển hợp lệ có thể hiển thị ngay và điều chỉnh count; hoàn tác đúng thẻ/count khi backend từ chối.
- Lỗi 409 tải lại dữ liệu có thẩm quyền, không áp snapshot cũ đè lên thay đổi mới từ HR khác. Ngăn đang mở phải đồng bộ theo applicationId.
- UT-02 hiện không có expectedVersion: kiểm trạng thái mới nhất dưới row lock, không hứa phát hiện mọi thao tác từ màn hình cũ bằng 409. Nếu thao tác vẫn hợp lệ với trạng thái hiện tại, chấp nhận kết quả backend; nếu không hợp lệ, nhận 409 rồi tải lại.
- Lỗi mạng/timeout có thể đã commit: hiển thị đang kiểm tra, gọi GET chi tiết/board để xác định trạng thái trước khi cho gửi lại; không tự replay POST.
- Gửi offer chỉ chuyển cột sau thành công. Hủy form hoặc lỗi validation giữ cột gốc và giữ nội dung nhập. Xác nhận đi làm cập nhật nhãn “Đã xác nhận đi làm” trên thẻ HIRED, không chuyển cột; ứng viên chấp nhận offer là thao tác chuyển OFFER → HIRED và được phản ánh khi tải lại board.
- Sau cập nhật vòng/lịch/offer, làm mới chi tiết đang mở và dữ liệu board liên quan; nextInterviewAt/count không được giữ dữ liệu cũ.
- Loading, empty, dependency error và retry có trạng thái riêng. STAFF luôn nhìn thấy nhãn Chỉ đọc.
- Khi đọc matching lỗi trong lúc đang lọc điểm, hiển thị lỗi bộ lọc và lựa chọn thử lại/bỏ lọc; không biến điểm chưa tải được thành 0, tổng 0 hoặc âm thầm bỏ bộ lọc. Khi không lọc điểm vẫn cho xem các thẻ với điểm tạm chưa tải được.
- Không realtime trong bản đầu: F5, mở lại ngăn và mutation thành công nạp dữ liệu mới.

## Kiểm chứng và nộp PR

- Backend: HR đúng/sai công ty, STAFF, CANDIDATE/MENTOR, JD rỗng, sáu cột rỗng, WITHDRAWN riêng.
- Kiểm tra count/lọc tên có dấu/lọc điểm 0/null/stale trên toàn tập trước phân trang; thứ tự ổn định khi trùng createdAt; Xem thêm không trùng thẻ.
- Kiểm tra nextInterviewAt với nhiều vòng, lịch huỷ/quá hạn, một ứng viên nộp lại nhiều lần.
- Kiểm tra cache bulk và refresh bulk không N+1 SQL/request; missing/timeout không làm mất điểm cũ hoặc biến thành 0.
- SQL log cho endpoint board với 10/100/1.000 đơn để chứng minh 1–2 statement local không tăng theo số thẻ. Log riêng truy vấn và HTTP request của service phụ thuộc.
- Playwright: SUBMITTED → OFFER hoàn tác và hiện lỗi; chuyển hợp lệ giữ qua F5; INTERVIEW → OFFER dùng form; OFFER → HIRED bị chặn, chỉ ứng viên chấp nhận mới chuyển; xác nhận đi làm chỉ xuất hiện đúng điều kiện; huỷ form không chuyển; thao tác tại ngăn không rời board; STAFF không kéo hoặc ghi.
- Kiểm tra hai HR cùng sửa, timeout sau commit, refresh khi đang lọc, đổi JD/tài khoản khi request cũ chưa hoàn tất.
- Kiểm tra desktop/tablet/mobile, keyboard drag/chuyển bước, focus trap và khôi phục focus khi đóng dialog/ngăn.
- PR `[UT-04] ...` vào `test`: mô tả DB/BE/FE, phụ thuộc UT-02/06/07, cách chạy, migration, SQL log, test và ảnh nghiệm thu.

## Cần duyệt cuối

Các lựa chọn kỹ thuật chính của bản này: reuse cache qua batch; lọc/phân trang metadata tại application layer (O(N) metadata/JD); refresh theo batch có tiến độ; endpoint gateway ưu tiên route `/jobs/{id}/board` tới recruitment. Sau khi duyệt tài liệu sẽ viết kế hoạch triển khai chi tiết và mới bắt đầu sửa code.
