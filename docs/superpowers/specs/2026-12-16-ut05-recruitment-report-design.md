# UT-05 · Báo cáo tuyển dụng

HR dùng báo cáo để theo dõi tuyển dụng của doanh nghiệp mình. STAFF dùng cùng màn hình để theo dõi nhiều doanh nghiệp và lọc theo khóa ứng viên. Mục tiêu là trả lời cả hai câu hỏi: trong kỳ có bao nhiêu hoạt động và bao nhiêu hồ sơ đã đi tiếp sau từng bước.

## Phương án

| Phương án | Lợi ích | Đánh đổi |
|---|---|---|
| Chia các tổng phát sinh trong kỳ | Bám trực tiếp các sự kiện trong kỳ | Tử và mẫu có thể thuộc các hồ sơ khác nhau, khiến tỷ lệ vượt 100% |
| Lấy nhóm hồ sơ nộp trong kỳ cho cả phễu | Theo dõi được một nhóm hồ sơ từ đầu đến cuối | Bỏ qua tiến độ của hồ sơ nộp trước kỳ và khó đưa lượt xem ẩn danh vào cùng nhóm |
| Đếm hoạt động trong kỳ và đo chuyển đổi theo từng cặp bước | Ghi nhận đủ hoạt động và đối chiếu tử, mẫu trên cùng hồ sơ cho từng cặp bước | Thêm truy vấn và cần giải thích rõ hai cách tính trên màn hình và trong Excel |

Chọn phương án thứ ba. Khối lượng trên phễu có thể tăng giữa hai bước. Mỗi tỷ lệ chuyển đổi hồ sơ có mẫu số riêng và nằm trong khoảng 0–100%.

## Quy tắc tính

- `from` và `to` là ngày lịch bao gồm cả hai đầu theo `Asia/Ho_Chi_Minh`. Truy vấn từ đầu ngày `from` đến trước đầu ngày sau `to`. Nếu bỏ cả hai, mặc định 30 ngày gồm hôm nay. Nếu chỉ truyền một đầu, sai định dạng hoặc `from > to`, trả lỗi 400.
- Lượt xem lấy từ `job_views.viewed_at`, mỗi dòng là một lượt. Ứng tuyển đếm từng `applications.id` theo `applications.created_at`. Hai lần ứng tuyển hợp lệ là hai hồ sơ.
- Phỏng vấn, offer và nhận việc lấy thời điểm đầu tiên của từng hồ sơ chuyển sang `INTERVIEW`, `OFFER` và `HIRED` trong `application_status_history`. Tìm mốc đầu tiên trên toàn bộ lịch sử trước khi lọc ngày. Gửi lại offer trong kỳ sau không tạo lượt offer mới.
- Với từng cặp Ứng tuyển → Phỏng vấn, Phỏng vấn → Offer và Offer → Nhận việc, mẫu số là số hồ sơ đạt bước trước trong kỳ. Tử số là số hồ sơ trong mẫu đã đạt bước sau từ mốc bước trước đến hết ngày `to`. Hồ sơ bỏ qua bước trước nằm ngoài mẫu của cặp đó.
- Lượt xem → Ứng tuyển dùng chỉ số **Đơn trên 100 lượt xem** = số đơn trong kỳ × 100 / lượt xem trong kỳ. Chỉ số này có thể lớn hơn 100 và dùng đơn vị đơn/100 lượt xem.
- Mẫu số bằng 0 trả `rate: null`. UI hiển thị dấu gạch, Excel để ô tỷ lệ trống. Mẫu dương với tử bằng 0 trả 0. Ba tỷ lệ chuyển đổi hồ sơ dùng thang 0–100. Cả bốn chỉ số làm tròn tối đa hai chữ số thập phân. Hồ sơ chưa tiến tiếp vào ngày `to` vẫn nằm trong mẫu nếu đạt bước trước trong kỳ.

## Dữ liệu và phân quyền

- `recruitment-service` điều phối báo cáo và tổng hợp hồ sơ. `company-service` tổng hợp lượt xem và cung cấp tên JD, doanh nghiệp có lượt xem. `profile-service` cung cấp ID ứng viên khớp tên khóa hiện tại trong hồ sơ. Các lời gọi nội bộ dùng cơ chế xác thực service hiện có. Mỗi service truy vấn schema của mình.
- Dùng `GROUP BY` trên các tập đã đếm đúng đơn vị. Ghép theo ID JD, ID công ty và ngày địa phương tương ứng với từng nhóm. JD hoặc công ty chỉ có lượt xem hay chỉ có hồ sơ vẫn xuất hiện. Dùng tên hiện hành nếu có, tên snapshot từ hồ sơ làm dự phòng. Tạo đủ ngày giữa hai mốc cho `byDay`.
- HR chỉ thấy doanh nghiệp xác định từ quan hệ HR đang hiệu lực. Bỏ qua `companyId` và `courseName` của HR. Áp dụng `jobId` bên trong phạm vi doanh nghiệp, nên JD ngoài phạm vi cho báo cáo rỗng. STAFF được xem toàn bộ và kết hợp các bộ lọc được hỗ trợ.
- Bộ lọc `courseName` dùng tên khóa hiện tại trong `candidate_profiles`, so khớp chính xác sau khi bỏ khoảng trắng ở hai đầu và không phân biệt hoa thường. Khi STAFF lọc khóa, ứng tuyển và lịch sử phải thuộc ứng viên khớp khóa. Lượt xem phải có `user_id` khớp cùng tập ứng viên. Không tìm thấy khóa cho kết quả rỗng.
- Báo cáo và xuất file dùng chung bộ lọc đã áp quyền và cùng logic tổng hợp. Nếu nguồn bắt buộc lỗi, trả lỗi và cho phép tải lại để người dùng phân biệt với kỳ thực sự rỗng.

## API và Excel

- Gateway công bố `GET /api/v1/reports/recruitment` và `GET /api/v1/reports/recruitment/export`, cùng query `from`, `to`, `companyId`, `jobId`, `courseName`. Bổ sung OpenAPI theo quy ước repo.
- JSON trả `totals`, `funnel`, `conversions`, `byJob`, `byCompany` và `byDay`. Các nhóm totals và breakdown mang năm cột số đếm. `funnel` giữ `{step, count, rate}`. `rate` là giá trị của chỉ số dẫn vào bước đó, cùng giá trị trong `conversions`, và là `null` ở lượt xem. UI dùng `count` cho biểu đồ phễu.
- `conversions` chứa `{fromStep, toStep, numerator, denominator, rate, unit}` cho bốn cặp bước. UI dùng đơn vị để gắn nhãn và hiển thị tử, mẫu. Dùng các bước cố định `VIEW`, `APPLICATION`, `INTERVIEW`, `OFFER`, `HIRED`.
- Excel là tệp `.xlsx` với ô số, gồm đúng ba sheet **Tổng quan**, **Theo JD**, **Theo doanh nghiệp**. Tổng quan có bộ lọc hiệu lực, tổng số, bảng tỷ lệ kèm tử và mẫu, và dữ liệu theo ngày. Hai sheet còn lại dùng các dòng breakdown từ cùng bộ tổng hợp. Số liệu giữa màn hình và file khớp khi dùng cùng bộ lọc trên cùng dữ liệu.

## Màn hình

Thêm mục **Báo cáo tuyển dụng** vào điều hướng HR và STAFF theo layout hiện có. STAFF có bộ lọc doanh nghiệp, JD và khóa. HR chọn ngày và JD của doanh nghiệp mình. Khi đổi doanh nghiệp, bỏ JD cũ nếu ngoài phạm vi mới. Nút xuất dùng bộ lọc của báo cáo đang hiển thị.

```text
Báo cáo tuyển dụng                              [Xuất Excel]
[Từ ngày] [Đến ngày] [Doanh nghiệp] [JD] [Khóa]

Lượt xem     Ứng tuyển     Phỏng vấn     Offer     Nhận việc
   10             5             3           1           0

Phễu theo số phát sinh              Tỷ lệ theo từng cặp bước
                                     Ứng tuyển → Phỏng vấn   60% (3/5)
Biểu đồ theo ngày

Bảng theo JD
```

Kỳ trống hiển thị số 0, đầy đủ ngày và trạng thái bảng rỗng. Dùng riêng trạng thái đang tải và lỗi. Giữ nhãn và số đọc được ở màn hình hẹp.

## Nghiệm thu và giao hàng

- Seed công ty A với 10 lượt xem, 5 ứng tuyển, 3 phỏng vấn, 1 offer và 0 nhận việc. Nếu tất cả mốc cùng trong kỳ và theo đúng thứ tự, kỳ vọng 50 đơn/100 lượt xem và ba tỷ lệ lần lượt là 60%, 33,33%, 0%.
- Thêm kỳ có 2 đơn mới, 5 phỏng vấn gồm 4 hồ sơ nộp kỳ trước và 1 hồ sơ nộp trong kỳ. Phễu phải có 5 phỏng vấn và tỷ lệ Ứng tuyển → Phỏng vấn phải là 50% (1/2). Kiểm tra mốc cuối ngày, hồ sơ tiến bước sau ngày `to` và offer gửi lại.
- Seed công ty B và ít nhất hai khóa, kèm lượt xem ẩn danh. Kiểm tra HR A truyền `companyId` B và JD B trên cả JSON lẫn Excel. Kiểm tra STAFF lọc khóa, kỳ trống, và mở file Excel đối chiếu ô số với màn hình.
- PR vào `test` có tiêu đề bắt đầu `[UT-05]`, hướng dẫn chạy, dữ liệu seed, kết quả kiểm tra, ảnh màn hình và OpenAPI. Tech stack theo repo gồm Java 21/Spring Boot, PostgreSQL/Flyway, Next.js/React/TypeScript. Dùng Apache POI cho Excel theo tiền lệ `company-service`.
