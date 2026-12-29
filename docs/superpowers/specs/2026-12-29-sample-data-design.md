# Dữ liệu mẫu cho demo và kiểm thử Rikkei Jobs

Ngày 29/12/2026 · Đã duyệt, gồm 10A và 11B · Đối chiếu nhánh `test` tại `25d37491`

## 1. Kết quả cần đạt

Người demo chọn được một bộ hồ sơ liên kết từ học tập đến nhận việc. Tester tra theo mã kịch bản, đăng nhập đúng vai trò, thực hiện bước tiếp theo và đối chiếu kết quả. Người vận hành xem trước thay đổi, nạp lại phần còn thiếu và dọn dữ liệu theo nhóm mà vẫn giữ nguyên công việc của team.

Đã thống nhất dùng Node.js 24 trong container chạy theo yêu cầu, CLI và GitHub Actions dùng chung công cụ. Hỗ trợ local, EC2 hiện tại và các đích demo, staging cấu hình sau. Không tự chạy khi deploy, không cấp thêm máy, không sao chép dữ liệu cá nhân thật. Việc duyệt thiết kế chưa phải lệnh nạp dữ liệu. Chưa xác minh cấu hình đang chạy trên EC2.

[Kế hoạch triển khai chi tiết](../plans/2026-12-29-sample-data.md) chia công việc thành ba phần, kèm điều kiện nghiệm thu.

### Quyết định về EC2 đã thống nhất

- **10A.** Hiển thị bộ dữ liệu mẫu chung với dữ liệu hiện có trên EC2 trong tìm kiếm, gợi ý và báo cáo. Giữ nguyên quy tắc phân quyền, trạng thái công khai và phạm vi doanh nghiệp. Chỉ tiêu ở mục 3 tính riêng phần mẫu nên tổng trên màn hình có thể cao hơn.
- **11B.** Mỗi tester có thể tạo bản sao kịch bản và khôi phục ngay trên EC2 dùng chung. Việc khôi phục một bản sao phải giữ nguyên dữ liệu chung và tiến độ của các tester khác. Cách tách bản sao tạm khỏi kết quả chung được đề xuất ở mục 6.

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

Workflow có các trường môi trường, hành động, nhóm `demo / testing / bulk / all`, cấu hình quy mô và `dry-run` mặc định bật. Cả CLI và workflow cho chọn phạm vi bộ chung hoặc bản sao, mã kịch bản và mã lần chạy theo mục đích. Xem trước không ghi DB, không tạo phiên hay gửi sự kiện. Kết quả liệt kê số lượng thêm, sửa, xóa, giữ lại và lý do chặn. CLI và workflow dùng chung cơ chế khóa. Thay đổi bộ chung và deploy lấy khóa độc quyền theo môi trường. Các lần chạy độc lập dùng khóa riêng theo mã lần chạy và không được chồng với thao tác độc quyền. Kiểm tra lại chênh lệch trước lúc ghi.

**Trường hợp team đã sử dụng dữ liệu mẫu.** Nếu HR tự tạo đơn liên quan đến hồ sơ mẫu hoặc tester sửa hồ sơ, công cụ phải phát hiện tham chiếu ngoài registry hoặc nội dung lệch dấu kiểm. Dừng thao tác có thể làm mất thay đổi trên toàn phạm vi liên quan trước khi ghi, kể cả xóa dây chuyền. Báo mã đối tượng và quan hệ vướng. Kiểm tra cả liên kết liên service không có khóa ngoại, tệp và ghi danh. Khi chưa phân biệt được nguồn gốc, giữ lại. Không có tùy chọn ép xóa.

### Bản sao kịch bản trên EC2

1. **Tạo.** Tester chọn `seed`, phạm vi bản sao và mã kịch bản. Công cụ trả về `runId`, phiên bản, mốc ngày, tài khoản theo vai trò và định danh các bản ghi. Dùng mẫu gốc đã lưu phiên bản để tạo riêng các đối tượng có thể thay đổi, kể cả tài khoản nghiệp vụ, lịch, tệp và ghi danh. Chỉ tham chiếu đọc các danh mục dùng chung. Yêu cầu tạo lặp do lỗi mạng trả về cùng lần chạy nếu dùng cùng mã yêu cầu.
2. **Truy cập.** Gắn người tạo bằng danh tính đã xác thực của người vận hành. Chỉ người tạo hoặc người quản trị được phân quyền mới quản lý bản sao. Dùng phiên thử nghiệm được cấp riêng để vào các vai trò được phép. Kiểm tra quyền phía server, kể cả khi truy cập trực tiếp bằng ID. Biết `runId` không cấp quyền. Không sao chép quyền admin. Thao tác thay đổi cấu hình toàn hệ thống nằm ngoài phạm vi bản sao.
3. **Tách dữ liệu.** Đề xuất chỉ hiển thị bản sao tạm trong phiên tương ứng để tránh làm tăng số liệu chung của 10A. Mọi truy vấn, chỉ mục, gợi ý, báo cáo và thông báo phân biệt bộ chung với từng bản sao. Ghi nhận `runId` và số phiên bản sau mỗi lần khôi phục trên các thao tác ghi, sự kiện, tác vụ nền và tài sản. Nếu một đường ghi không chứng minh được phạm vi, chặn thao tác đó và báo rõ. Không cho phép thay đổi chéo giữa hai bản sao hoặc từ bản sao vào bộ chung.
4. **Khôi phục.** Chọn `reset` với phạm vi bản sao và `runId`. Khóa lần chạy đó, ngừng nhận ghi mới, chờ tác vụ đang xử lý kết thúc và kiểm tra liên kết bất thường. Sau khi sao lưu, dựng lại đúng trạng thái ban đầu từ phiên bản đã lưu. Giữ `runId`, tăng số phiên bản, vô hiệu hóa phiên cũ và từ chối sự kiện đến muộn của phiên bản trước. Chỉ mở lại sau khi kiểm tra đạt. Nếu lỗi, giữ bản sao ở trạng thái chờ phục hồi và cho tester khác tiếp tục làm việc.
5. **Kết thúc.** `status` và `verify` báo riêng số lượng, phiên bản và xung đột từng lần chạy. `clean` theo `runId` chỉ thu hồi tài nguyên thuộc lần chạy đó. Các thao tác trên bộ chung kể cả nhóm `all` không bao gồm bản sao. Thiếu mã khi reset hoặc clean bản sao phải báo lỗi, không chuyển sang bộ chung. Nếu một phiên đang dùng tài nguyên nền mà thao tác trên bộ chung sẽ thay đổi, chặn thay đổi gây xung đột.

### Sao lưu và phục hồi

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
6. Hai tester cùng tạo UT-OFFER-01 trên một máy. A nhận offer, B giữ offer đang chờ. A reset và có thể làm lại từ bước gửi offer. B vẫn thấy offer đang chờ và có thể trả lời. Kiểm tra phiên cũ, sự kiện gửi muộn, truy cập chéo bằng ID và thử reset bản sao của người khác đều bị chặn. Xóa bản sao A giữ nguyên bản sao B, số liệu chung và dữ liệu Campus của B.
7. Trong phiên thông thường, xác minh một hồ sơ mẫu công khai và hồ sơ có sẵn đủ điều kiện cùng xuất hiện khi tìm kiếm. Kiểm tra bộ lọc, quyền xem hồ sơ riêng tư và tổng báo cáo có cả hai nguồn hợp lệ, không tính các bản sao tạm.

Người triển khai chọn thư viện sinh dữ liệu, kích thước lô, cấu trúc module và định dạng báo cáo theo kết quả đo. Trước lần chạy EC2 cần kiểm tra chế độ đăng nhập đang bật, bộ nhớ và đĩa, tuyến email, lưu trữ Campus, tài khoản hiện có và môi trường được phép ghi.
