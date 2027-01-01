# Tra cứu bộ mẫu dùng chung

Mở danh sách riêng do người vận hành cấp sau khi bộ mẫu đã qua `verify`. Tìm mã ở `scenarios[].id`, lấy khóa và ID ở `records`. Nối khóa với `accounts[].key` để xem vai trò và mã đăng nhập. Ví dụ minh họa, `demo/interview/0001` dẫn tới `demo/application/0001`, `demo/job/0001`, `demo/cv/0001` và `demo/profile/0001`. Dùng ID trong danh sách của đúng môi trường và phiên bản.

Ứng viên (UV), mentor (MT) và cán bộ (CB) vào Campus bằng mã LMS. HR dùng email doanh nghiệp. Nhận mật khẩu qua kho bí mật của nhóm vận hành. Quản trị viên (QT) dùng tài khoản nền được cấp riêng, chỉ xem trên bộ chung. Không đưa danh sách, cookie, liên kết đánh giá hoặc thông tin đăng nhập vào Git.

Mỗi dòng dưới đây giả định đã đăng nhập đúng vai trò, đúng công ty và còn hiệu lực tại ngày mốc. Bước ghi cần môi trường thử riêng. Để làm lại, đóng phiên, dựng lại bộ thử tạm theo cùng phiên bản và ngày mốc. Không chạy reset trên dữ liệu đã được người khác dùng. Nếu có xung đột, giữ nguyên và gửi mã bản ghi cho người vận hành. Riêng tin đã lưu, bấm **Bỏ lưu** trong cùng trình duyệt.

## Làm lại UT-OFFER-01 trên bản sao

Theo [hướng dẫn tạo và gỡ riêng](operations.md#tạo-và-gỡ-riêng-một-bản-sao), A và B tự tạo cùng kịch bản. Dùng hai hồ sơ trình duyệt độc lập và URL riêng của mỗi người. Trong từng bản sao, HR gửi offer ở chi tiết đơn, sau đó ứng viên A chấp nhận. B để offer đang chờ. A đặt lại đúng runId của mình. Khi A đang dựng lại, B tải lại đơn và kiểm tra vẫn có thể thu hồi offer. A mở URL mới, xác nhận có nút **Gửi offer** và gửi lại. Sau khi A dọn bản sao, ứng viên B vẫn có thể chấp nhận offer ban đầu. Phiên chung dùng để đối chiếu báo cáo. Không dùng số liệu riêng của A hoặc B để tính chỉ tiêu bộ chung.

## Danh mục

Cột cuối chỉ tới bài kiểm tra trong [suite live](../../scripts/sample-data/test/live) cho phần đã nêu. “Thủ công” là phần chưa tự động kiểm chứng. Đối chiếu mã với [hợp đồng API](../api/). Dùng `node scripts/sample-data/test/live.mjs shared` để kiểm tra hai kích thước trên hạ tầng tạm, bao gồm [Playwright](../../web/e2e/sample-shared.spec.ts). Lệnh verify tĩnh không tạo phiên.

| Mã | Vai trò và bước | Kết quả | Kiểm tra |
|---|---|---|---|
| NT-01 | UV, MT, CB, HR, QT đăng nhập rồi mở trang chính | Mỗi người vào đúng không gian | shared |
| NT-02 | HR demo/hr/0001 gọi trang cán bộ và tìm theo JD testing/job/0001 của công ty khác | Bị chặn, không lộ ứng viên | company |
| NT-05 | UV vào LMS hai lần, so ID | Một người dùng | identity |
| NT-08 | HR xuất Excel danh sách ứng viên | Không lộ liên hệ | Thủ công |
| NT-11 | Mỗi vai trò mở điều hướng và kiểm tra giao diện | Đúng mục theo quyền | Thủ công |
| NT-12 | QT mở kỹ năng, trọng số, mẫu phiếu và nhật ký | Xem được cấu hình nền, không sửa | Thủ công |
| NT-16 | HR lọc trên full và đo thời gian khi bộ đệm nóng | Dưới 1 giây theo hợp đồng | Thủ công |
| HS-01 | UV mở hồ sơ vừa đồng bộ | Khớp tên và mã LMS | profile, UI thủ công |
| HS-02 | UV so hồ sơ thiếu mục, học vấn, ảnh, kỹ năng tự khai | Mục thiếu để trống, ảnh và điểm đúng | profile, learning |
| HS-03 | UV xem dự án và thêm ảnh minh họa | Ảnh thuộc dự án, thay đổi ngoài bộ mẫu chặn dọn | profile, tải ảnh thủ công |
| HS-04 | UV tải CV của mình rồi thử CV khác | PDF đúng dấu và đúng chủ, CV khác bị từ chối | shared |
| HS-05 | UV kiểm tra hiển thị công khai rồi ẩn hồ sơ, HR tìm lại | Hồ sơ ẩn rời kết quả | company, duyệt UI thủ công |
| DN-01 | CB mở hàng chờ của testing/company/0002, HR xem thành viên | Đơn chờ riêng, hai HR hoạt động mỗi công ty | company |
| DN-02 | HR so JD nháp, chờ, đã duyệt, đóng, đối chiếu chi nhánh | Chỉ tin đang mở cho phép nộp | company, nộp vào tin đóng thủ công |
| DN-03 | HR tìm theo từ khóa chung của hai hồ sơ công khai và một hồ sơ ẩn | Chỉ hai nguồn hợp lệ, không có liên hệ | shared, company |
| DN-04 | UV lưu JD, tải lại trong cùng phiên | Nút Bỏ lưu còn hiển thị | shared |
| DN-05 | HR mở hồ sơ công ty và chi nhánh | Đúng doanh nghiệp, logo và thành viên | company, UI thủ công |
| DN-06 | HR đồng bộ chỉ mục, so điểm khớp kỹ năng | Điểm mới và đúng JD | company, internships-ai |
| DN-07 | CB xem tin chờ, duyệt rồi mở lại | Trạng thái và người duyệt cập nhật | company kiểm tra đổi phiên bản, UI thủ công |
| DN-MEET | HR thử đổi khung giờ có Meet | Chỉ dùng Meet giả lập | recruitment, cấu hình OAuth thủ công |
| UT-01 | UV chưa nộp chọn CV và JD mở, nộp hai lần rồi rút | Không trùng đơn, giữ bản PDF lúc nộp | recruitment, profile |
| UT-02 | HR chọn SUBMITTED, sàng lọc và xem tư vấn | Có lịch sử chuyển trạng thái | recruitment, tư vấn thủ công |
| UT-03 | HR chưa có đơn hỏi liên hệ, CB xét yêu cầu | Chặn trước duyệt, sau duyệt có nhật ký | company, duyệt thủ công |
| UT-04 | HR lọc Kanban theo từng trạng thái | Tổng đúng trong công ty | recruitment |
| UT-05 | HR lọc theo tháng, người tuyển và công ty rồi so đơn, thông báo và thư thử | Tổng đúng nguồn, không phát lại thư cũ | recruitment kiểm tra tháng, lọc HR và thư thủ công |
| UT-06 | UV chọn lại lịch 0003, thử lịch đã hủy 0004 rồi chọn khung thay thế | Không nhân đôi, chặn lịch cũ | recruitment |
| UT-07 | UV chọn offer SENT ở testing và từ chối | Offer DECLINED, lịch sử cập nhật | Thủ công |
| UT-OFFER-01 | HR mở đơn demo 0001 có vòng cuối PASS, chọn chi nhánh và hạn trước ngày bắt đầu, gửi offer. UV nhận rồi HR thử xác nhận sớm | ACCEPTED, HIRED, xác nhận sớm trả 409 | shared, recruitment |
| UT-OFFER-02 | HR mở đơn demo 0002 đã nhận offer đến ngày đi làm, xác nhận hai lần. HR công ty khác thử xem | Một việc làm, không đổi thời điểm, công ty khác nhận 404 | shared, recruitment |
| UT-NOTIFICATIONS | UV mở chuông, so tiêu đề và đơn, đánh dấu đã đọc | Cập nhật đúng người và số chưa đọc | shared kiểm tra tiêu đề, đánh dấu thủ công |
| DG-02 | UV mở mẫu và xem tự đánh giá | Đủ tiêu chí và điểm | learning |
| DG-03 | UV so điểm thành phần với điều kiện huy hiệu | Đạt ngưỡng mới nhận huy hiệu Java | learning |
| DG-04 | MT mở phiếu, UV so nhận xét với tự đánh giá | Khớp điểm có minh chứng | learning, internships-ai |
| DT-01 | UV chọn mục tiêu và xem chênh lệch | Thiếu đúng kỹ năng | learning |
| DT-02 | UV mở gợi ý và ghi danh, MT chấm điểm, làm mới hai lần | Khớp Campus, không trùng minh chứng | learning, điểm chưa đạt thủ công |
| DT-03 | UV mở lộ trình và bước đang học | Tiến độ đúng khóa | learning |
| DT-04 | CB lọc báo cáo theo lớp và khóa | Tổng đúng học viên | learning |
| TT-01 | UV mở kỳ thực tập và nhiệm vụ | Đúng đợt, mentor và điểm | internships-ai |
| TT-02 | CB đối chiếu phân công với đơn HIRED | Đúng người và JD thực tập | internships-ai |
| TT-03 | HR xem tiến độ rồi thử người ngoài công ty | Xem đúng phạm vi | internships-ai |
| TT-04 | MT nhận liên kết từ hệ thống thử, thử hết hạn rồi dùng liên kết mới gửi nhận xét | Chặn hết hạn và sai người, cập nhật điểm | internships-ai |
| AI-01 | UV xem việc gợi ý | Khớp kỹ năng và JD | internships-ai |
| AI-02 | UV mở bản nháp CV | Dữ liệu mô phỏng đúng dự án | internships-ai |
| AI-03 | UV mở phiên luyện tập | Có năm câu hỏi | internships-ai |
| AI-04 | UV gửi câu hỏi nghề nghiệp | Trả lời mô phỏng, che dữ liệu cá nhân | internships-ai |
| AI-05 | UV thử vượt giới hạn và mở nhật ký | Chặn quá lượt và sai quyền | internships-ai |

Sau mỗi thao tác offer, kiểm tra báo cáo tháng, thông báo của người nhận và MailHog trên môi trường thử. Phần đối chiếu thư sau từng thao tác cần kiểm tra thủ công. Không kết nối SMTP thật, Google thật hoặc AI bên ngoài.
