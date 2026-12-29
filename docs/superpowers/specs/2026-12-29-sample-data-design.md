# Dữ liệu mẫu cho demo và kiểm thử Rikkei Jobs

Ngày 29/12/2026 · Bản thiết kế chờ duyệt · Đối chiếu nhánh `test` tại `25d37491`

## 1. Kết quả cần đạt

Người demo chọn được một bộ hồ sơ liên kết từ học tập đến nhận việc. Tester tra theo mã kịch bản, đăng nhập đúng vai trò, thực hiện bước tiếp theo và đối chiếu kết quả. Người vận hành xem trước thay đổi, nạp lại phần còn thiếu và dọn dữ liệu theo nhóm mà vẫn giữ nguyên công việc của team.

Đã thống nhất dùng Node.js 24 trong container chạy theo yêu cầu, CLI và GitHub Actions dùng chung công cụ. Hỗ trợ local, EC2 hiện tại và các đích demo, staging cấu hình sau. Không tự chạy khi deploy, không cấp thêm máy, không sao chép dữ liệu cá nhân thật. Việc duyệt thiết kế chưa phải lệnh nạp dữ liệu. Chưa xác minh cấu hình đang chạy trên EC2.

Các quy tắc chi tiết về mã định danh, xử lý xung đột, phân bổ và nghiệm thu dưới đây là đề xuất để duyệt.

### Hai quyết định còn mở về EC2

1. **Ai thấy dữ liệu mẫu?** Nếu EC2 chỉ phục vụ demo và kiểm thử nội bộ, đề xuất hiển thị chung để team kiểm tra bộ lọc và báo cáo trong điều kiện sử dụng thực tế. Nếu có người dùng thật, đề xuất dùng một bộ dịch vụ demo riêng trên cùng máy khi đủ tài nguyên, tách DB, Campus, tác vụ nền, thư, tệp và chỉ mục. Kiểm tra cả chiều người dùng thật tìm thấy hồ sơ mẫu và chiều tài khoản mẫu truy cập dữ liệu thật. Khi chưa xác định đối tượng sử dụng, chưa cho ghi lên EC2.
2. **Chạy lại ở đâu?** Đề xuất cho phép kiểm thử thủ công trên EC2 và dùng môi trường cô lập để lặp kịch bản có thay đổi dữ liệu. Nếu cần lặp ngay trên EC2 dùng chung, phải bổ sung truy vết từng lần chạy qua các service và tác vụ nền theo mục 6. Cả hai phương án vẫn có sáu lệnh quản lý bộ mẫu.

## 2. Các phương án

| Phương án | Lợi ích | Giới hạn |
|---|---|---|
| SQL | Nạp nhanh, đặt được ngày lịch sử | Khó giữ đúng xử lý phụ và dữ liệu ngoài PostgreSQL |
| API | Dùng logic nghiệp vụ hiện hữu | Nhiều lượt gọi, khó tái hiện lịch sử 12 tháng |
| Hybrid, đã chọn | SQL cho khối lượng lớn, API cho quy tắc nghiệp vụ, bộ sinh chung cho mock và tài sản | Phải quản lý phiên bản schema, thứ tự ghi và khôi phục giữa các hệ thống |

## 3. Quy mô và tính chân thực

Chỉ đếm đối tượng thuộc bộ mẫu. Tài khoản, seeder dev và bản ghi có sẵn đứng ngoài chỉ tiêu. Mặc định EC2 dùng cấu hình đầy đủ sau khi kiểm tra đích. Local có thể chọn cấu hình đầy đủ.

| Đối tượng | Local gọn | EC2, demo, staging |
|---|---:|---:|
| Ứng viên, mỗi người một hồ sơ và một CV hệ thống xuất được PDF | 100 | 1.000 |
| Doanh nghiệp | 5 | 20 |
| HR | 10 | 40 |
| Tin tuyển dụng | 30 | 150 |
| Đơn ứng tuyển | 100 | 800 |
| Lịch phỏng vấn | 20 | 200 |
| Mentor | 5 | 15 |
| Khóa học | 10 | 30 |

Bản đầy đủ có 50 ứng viên demo, 150 kiểm thử và 800 phục vụ tìm kiếm, phân trang, báo cáo. Bản gọn lần lượt có 10, 30, 60. Các nhóm không trùng nhau. Đề xuất thêm một cán bộ mẫu và dùng quản trị viên demo được ủy quyền sẵn, không tự cấp thêm quyền admin. Bảng tra cứu phải nêu rõ các vai trò dùng chung.

- Phân nhóm chính của 1.000 hồ sơ gồm 300 sinh viên, 200 thực tập sinh, 250 fresher, 150 junior, 80 middle, 20 senior. Phân bổ theo vị trí thực có trong danh mục, gồm Java, frontend, backend, fullstack, mobile, AI/data, kiểm thử, DevOps, UI/UX và BA. Dùng nhãn kịch bản cho thuộc tính chưa có trong schema.
- Sinh tên tiếng Việt, địa chỉ liên hệ giả lập, avatar minh họa, logo doanh nghiệp hư cấu, kỹ năng, học vấn, chứng chỉ, dự án, mức lương và JD phù hợp. Có hồ sơ thiếu trường tùy chọn nhưng vẫn xuất được CV. Có ứng viên chưa ứng tuyển và người nộp nhiều tin khác nhau.
- Dùng mốc ngày theo Asia/Ho_Chi_Minh lưu khi tạo bộ mẫu. Lịch sử trải 12 tháng tính đến mốc, có biến động từng tháng và lịch hẹn sắp tới. Ngày đăng tin đi trước đơn, vòng phỏng vấn theo thứ tự, offer và nhận việc theo trạng thái hợp lệ. Không đặt lịch chồng cho cùng người. Chạy lại giữ mốc, chỉ đổi mốc khi yêu cầu reset có ghi rõ ngày mới. Báo khi lịch demo đã qua.
- Dùng [CV hệ thống HS-04](../../api/HS-04-cv.md) để dựng PDF riêng từ hồ sơ khi tải. Khi nghiệp vụ cần bản chụp lúc nộp, lưu đúng PDF tại thời điểm đó. Luồng dùng [mock JD/CV](../../../mock/jd-cv.js) tra theo mã CV và chủ sở hữu, không dùng chung sample.pdf cho nhóm mới. Hình và PDF lưu riêng theo bộ mẫu nếu cần tệp, có danh mục và checksum.

## 4. Cách tạo và liên kết dữ liệu

CLI nhận môi trường, cấu hình quy mô, nhóm, hành động và tùy chọn xem trước. Workflow thủ công **Manage Sample Data** gọi cùng phiên bản CLI trong mạng Docker nội bộ trên đích đã khai báo. Không truyền chuỗi kết nối tùy ý qua form. Chỉ chạy phiên bản tương thích với release đang triển khai.

1. Kiểm tra đích, phiên bản migration, cờ bật dữ liệu mẫu, trạng thái dịch vụ, dung lượng, nơi lưu tệp, chế độ LMS, luồng gửi thư và khả năng sao lưu. Đích chưa xác định quyền ghi chỉ cho phép kiểm tra đọc. Tách quyền chạy workflow theo môi trường. Không mở cổng PostgreSQL hay mock ra Internet.
2. Sinh một danh mục dự kiến từ phiên bản bộ mẫu, hạt giống cố định và mốc ngày. Mỗi đối tượng có khóa logic ổn định theo nhóm, loại và số thứ tự. Đối chiếu mã LMS, email, khóa nghiệp vụ, ràng buộc duy nhất và quyền sở hữu trước khi ghi. Trùng bản ghi ngoài bộ mẫu thì dừng và báo rõ, không nhận làm dữ liệu mẫu.
3. Nạp danh mục nền, người dùng LMS và Identity, doanh nghiệp, thành viên HR, hồ sơ, CV và tin. Sau đó tạo đơn, phỏng vấn, offer, đánh giá, học tập, thực tập, thông báo và lịch sử AI. Danh mục nền có sẵn chỉ tham chiếu đọc. Ghi dữ liệu lịch sử theo lô SQL có tham số và giao dịch theo từng nhóm phụ thuộc. Không tắt khóa ngoại hay sửa migration cũ.
4. Dùng API hoặc hàm nghiệp vụ của service cho các bước cần kiểm tra quyền, liên kết SSO, chuyển trạng thái trực tiếp, dựng CV và đồng bộ chỉ mục tìm kiếm. Không ghi hai lần cùng sự kiện. Với bản ghi lịch sử tạo bằng SQL, tái tạo dữ liệu dẫn xuất bằng cơ chế của service và đối chiếu qua màn hình hoặc API đọc. Giới hạn số tác vụ đồng thời trên EC2.
5. Ghi nhật ký tiến độ, kiểm tra liên kết, rồi công bố danh sách tài khoản và kịch bản sẵn sàng. Lỗi giữa chừng đánh dấu bộ mẫu chưa hoàn tất. Tiếp tục từ bước đã xác nhận bằng cùng phiên bản. Nếu API mất phản hồi, tra cứu bằng khóa nghiệp vụ trước khi thử lại. Dừng khi không xác định được kết quả.

Mỗi nhóm tự có công ty, tin và kịch bản cần thiết. Thành phần dùng chung được ghi nhận phụ thuộc riêng. Chạy một nhóm chỉ thêm phần nền còn thiếu. Dọn một nhóm không xóa thành phần nhóm khác còn dùng. Tổng khi chạy cả ba nhóm bằng cấu hình all, bất kể thứ tự.

## 5. Đăng nhập, tích hợp và quyền riêng tư

- Tất cả tài khoản mới phải đăng nhập được theo vai trò. HR dùng luồng doanh nghiệp. Các vai trò LMS dùng mã hoặc email qua [Campus portal](../../lms-google-production.md) nếu đang bật. Danh sách tra cứu dành cho team hỗ trợ tìm theo mã, vai trò, kịch bản. Chế độ chọn tài khoản local dùng tìm kiếm phân trang thay cho danh sách dài.
- [Campus](../../../mock/lms-portal.js), [SSO demo](../../../server/services/identity-service/src/main/java/com/rikkei/jobs/identity/controller/DemoSsoController.java) và [web local](../../../web/src/services/lms-mock.service.ts) hiện giới hạn sáu tài khoản. Mở rộng theo danh mục tài khoản mẫu đang hoạt động, kiểm tra đúng vai trò phía server. Giữ sáu tài khoản cũ hoạt động như trước. Không mở đường cấp vé dev công khai, không nới xác thực admin. Giữ bí mật ngoài Git, log và báo cáo. Không đổi mật khẩu người dùng cũ.
- Mock đọc thêm danh mục mẫu có phiên bản, giữ nguyên dữ liệu nền và ghi danh Campus hiện tại. Chỉ đổi phiên bản sau khi kiểm tra, hỗ trợ hoàn nguyên. Đồng bộ lại LMS không tạo tài khoản thứ hai hoặc xóa dữ liệu người dùng.
- Chỉ dùng địa chỉ nhận thử nghiệm và MailHog cho thư mẫu, kể cả tác vụ chạy muộn. Chặn trước khi gửi nếu người nhận ngoài phạm vi hoặc định tuyến chưa chắc chắn. Meet dùng mock. Tạo lịch sử AI bằng dữ liệu mô phỏng, không gọi nhà cung cấp thật khi seed. Giữ nguyên tích hợp của người dùng khác. Không phát lại thư mời và thông báo cũ.

## 6. Vận hành và bảo vệ dữ liệu

Registry riêng trong PostgreSQL lưu môi trường, phiên bản, nhóm, khóa logic, ID thật, dấu kiểm nội dung do công cụ ghi, liên kết phụ thuộc, tệp và lần chạy. Ghi registry cùng giao dịch SQL. Với API hoặc tệp, ghi ý định trước và kết quả sau để đối soát khi bị ngắt. Không suy luận quyền xóa từ tiền tố, email hoặc khoảng ID.

| Lệnh | Hành vi |
|---|---|
| status | Đọc số lượng dự kiến, thực tế, phiên bản, lần lỗi gần nhất và xung đột |
| verify | Đọc và kiểm tra dữ liệu, tệp, liên kết, thời gian và quyền sở hữu. Báo riêng các phép thử đăng nhập cần tạo phiên |
| seed | Bổ sung phần thiếu, giữ bản ghi đã có. Chạy lại cùng tham số không nhân đôi |
| update | Áp dụng chênh lệch phiên bản cho phần công cụ quản lý còn nguyên trạng. Không tự xóa phần dư |
| reset | Khôi phục nhóm hoặc kịch bản về trạng thái gốc sau khi kiểm tra xung đột |
| clean | Xóa đúng phần được sở hữu theo thứ tự ngược phụ thuộc, giữ nhật ký |

Workflow có các trường môi trường, hành động, nhóm `demo / testing / bulk / all`, cấu hình quy mô và `dry-run` mặc định bật. CLI hỗ trợ thêm lọc theo mã kịch bản. Xem trước không ghi DB, không tạo phiên hay gửi sự kiện. Kết quả liệt kê số lượng thêm, sửa, xóa, giữ lại và lý do chặn. Khi áp dụng, khóa theo môi trường dùng chung giữa CLI và workflow, không chạy chồng với deploy. Kiểm tra lại chênh lệch trước lúc ghi.

**Trường hợp team đã sử dụng dữ liệu mẫu.** Nếu HR tự tạo đơn liên quan đến hồ sơ mẫu hoặc tester sửa hồ sơ, công cụ phải phát hiện tham chiếu ngoài registry hoặc nội dung lệch dấu kiểm. Dừng thao tác có thể làm mất thay đổi trên toàn phạm vi liên quan trước khi ghi, kể cả xóa dây chuyền. Báo mã đối tượng và quan hệ vướng. Kiểm tra cả liên kết liên service không có khóa ngoại, tệp và ghi danh. Khi chưa phân biệt được nguồn gốc, giữ lại. Không có tùy chọn ép xóa.

Mặc định đề xuất chạy lại bài test trong môi trường cô lập với DB, mock và tệp dùng riêng mỗi lần, sau đó hủy đúng tài nguyên của lần chạy. Nếu chọn chạy lại ngay trên EC2 dùng chung, tạo bản sao kịch bản trong phạm vi thử nghiệm riêng có mã lần chạy. Chỉ đánh dấu kết quả phát sinh thuộc lần chạy nếu truy được nguồn gốc từ phiên kiểm thử và các đối tượng đều nằm trong phạm vi đó. Reset chỉ thu hồi kết quả thử nghiệm có bằng chứng này. Mọi thao tác thủ công không gắn lần chạy được bảo vệ. Bản sao tạm được đếm riêng và dọn sau khi kiểm tra.

Trước update, reset hoặc clean, sao lưu [PostgreSQL](../../../scripts/deploy/backup-db.sh), registry, danh mục tệp, tài sản và trạng thái Campus nhất quán. Tạm ngăn ghi vào phạm vi ảnh hưởng trong lúc chụp và thay đổi. Thiếu bản sao hợp lệ thì dừng. Khi thất bại, rollback giao dịch đang mở và bù trừ theo nhật ký chỉ cho phần đã xác minh do công cụ tạo hoặc sửa. Khôi phục bản sao vào nơi tách biệt để đối chiếu khi cần, không tự ghi đè cả DB đang dùng.

## 7. Kịch bản cho team

Bàn giao bảng tra cứu gồm mã kịch bản, vai trò và mã đăng nhập, mã hồ sơ, JD và đơn liên quan, tiền điều kiện, từng bước, kết quả mong đợi, cách khôi phục. Chỉ dẫn nơi lấy thông tin đăng nhập được cấp quyền. Không ghi mật khẩu. Ma trận dưới đây là các kịch bản đại diện. Khi triển khai phải đối chiếu từng tính năng đang chạy với [hợp đồng API](../../api) và đánh dấu rõ phần chưa kiểm chứng.

| Nhóm | Điểm bắt đầu và thao tác | Kết quả cần kiểm |
|---|---|---|
| NT | Đăng nhập từng vai trò, đồng bộ LMS hai lần, thử truy cập trái quyền | Đúng người, không trùng, chặn sai quyền |
| HS | Hồ sơ riêng tư, công khai, thiếu mục, portfolio, tải CV | Đúng nội dung và quyền xem, không lộ CV người khác |
| DN | HR chờ duyệt, tin nháp, mở, đóng, tìm ứng viên và lưu tin | Đúng điều kiện duyệt, kết quả lọc và phạm vi công ty |
| UT | Ứng tuyển, nộp trùng, rút, sàng lọc, liên hệ, Kanban, hẹn và đổi lịch, nhận hoặc từ chối offer | Đúng trạng thái, quyền liên hệ, lịch sử, thông báo và báo cáo |
| DG | Tự đánh giá, mentor nhận xét, so sánh và huy hiệu | Điểm và điều kiện cấp huy hiệu khớp bằng chứng |
| DT | Chênh lệch kỹ năng, gợi ý khóa, lộ trình, ghi danh và chấm điểm | Tiến độ Jobs khớp Campus, xử lý đạt và chưa đạt |
| TT | Phân công thực tập, tiến độ, gửi liên kết đánh giá | Đúng doanh nghiệp, chặn liên kết hết hạn, cập nhật kết quả |
| AI | Gợi ý việc, viết CV, luyện phỏng vấn, trợ lý, giới hạn lượt | Phản hồi giả lập, che thông tin cá nhân, nhật ký đúng quyền |
| Báo cáo | Lọc theo tháng, HR và doanh nghiệp, đối chiếu thông báo | Tổng theo dữ liệu nguồn và quyền xem, thư thử chỉ ở MailHog |

Ví dụ theo [UT-07](../../api/UT-07-offer-employment.md), chuẩn bị hai đơn để demo trong cùng buổi.

- UT-OFFER-01 có các vòng đã kết thúc, vòng cuối PASS. HR chọn chi nhánh hợp lệ và gửi offer có hạn trả lời trước ngày bắt đầu. Ứng viên chấp nhận, offer chuyển ACCEPTED, đơn chuyển HIRED. HR chưa thể xác nhận đi làm sớm.
- UT-OFFER-02 đã nhận offer và đến ngày bắt đầu. HR xác nhận đi làm hai lần, chỉ có một bản ghi việc làm và thời điểm xác nhận giữ nguyên. HR công ty khác không xem được đơn. Đối chiếu thư thử và báo cáo sau từng bước.

## 8. Điều kiện nghiệm thu

1. Chạy cả cấu hình gọn và đầy đủ trên môi trường thử cô lập. Đúng số lượng mục 3, đủ 12 tháng, có lịch tương lai. Kiểm tra đủ cả bảy trạng thái đơn SUBMITTED, SCREENING, INTERVIEW, OFFER, HIRED, REJECTED, WITHDRAWN và năm trạng thái offer SENT, ACCEPTED, DECLINED, EXPIRED, REVOKED. Không có tham chiếu mồ côi.
2. Thử đăng nhập toàn bộ tài khoản bằng luồng tương ứng trong môi trường thử có giới hạn tốc độ. Xuất và đọc được từng PDF, đúng chủ sở hữu, dấu tiếng Việt, hình ảnh và quyền truy cập. Kiểm thử trình duyệt cho từng vai trò và các luồng xuyên service. Không có email ra ngoài hoặc cuộc gọi dịch vụ thật trong quá trình sinh mẫu.
3. Chạy seed hai lần, chạy theo nhóm khác thứ tự, đổi phiên bản, ngắt giữa từng giai đoạn, tiếp tục và thử hai lệnh đồng thời. Không trùng ID, đơn, sự kiện, tệp hoặc ghi danh. Xem trước khớp thay đổi thực tế khi đầu vào không đổi.
4. Trên bản sao thử, cài bản ghi ngoài bộ mẫu, sửa bản ghi mẫu, tạo liên kết chéo rồi chạy update, reset và clean. Xác minh dữ liệu team và sáu tài khoản cũ còn nguyên. Diễn tập lỗi sao lưu và phục hồi cả DB, Campus và tài sản. Kiểm tra reset bản sao kịch bản không ảnh hưởng nhóm khác.
5. Đối chiếu CLI và workflow cùng tham số. Báo cáo có phiên bản, thời gian, dung lượng, số lượng theo nhóm, lỗi và mã thoát khác 0 nếu chưa hoàn tất. Chạy thử trên local trước khi đề xuất áp dụng trên EC2.

Người triển khai chọn thư viện sinh dữ liệu, kích thước lô, cấu trúc module và định dạng báo cáo theo kết quả đo. Trước lần chạy EC2 cần kiểm tra chế độ đăng nhập đang bật, bộ nhớ và đĩa, tuyến email, lưu trữ Campus, tài khoản hiện có và môi trường được phép ghi.
