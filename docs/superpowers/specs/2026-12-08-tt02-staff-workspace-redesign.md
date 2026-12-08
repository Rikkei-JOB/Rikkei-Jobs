# TT-02 — Thiết kế lại màn Ghép thực tập

Trạng thái: người dùng đã duyệt thiết kế chi tiết ngày 2026-12-08. Người dùng đã chọn hướng danh sách nhu cầu + khung ghép.

## Mục tiêu và phương án

Giúp STAFF nhìn thấy nhu cầu và số người chờ, chọn đúng ứng viên/đợt và tiếp tục ghép nhanh. Hai hướng đã trao đổi: chỉnh nhẹ form hiện có (ít thay đổi nhưng vẫn phụ thuộc ba dropdown), hoặc danh sách nhu cầu cạnh khung ghép (rõ ngữ cảnh, cần thay bố cục). Người dùng chọn hướng thứ hai. Giữ các quy tắc nghiệp vụ TT-02 đã duyệt, quyền STAFF, xử lý lỗi PM và phục hồi ghép.

## Bố cục đã đề xuất

- Đầu trang gọn: tiêu đề “Ghép thực tập”, một dòng hướng dẫn, nút “Tải lại”. Bỏ banner minh họa lớn để nhu cầu và nút ghép xuất hiện sớm.
- Hai tab “Ghép ứng viên” và “Lịch sử phân công”; không tải danh sách lịch sử khi tab chưa mở.
- Desktop từ 1024px: lưới hai cột 60% danh sách nhu cầu / 40% khung ghép. Khung ghép bám theo vùng nhìn khi cuộn, không che header/footer. Tablet và mobile: xếp dọc, danh sách trước form, không có vùng cuộn lồng nhau cố định chiều cao.
- Danh sách nhu cầu dùng thẻ chọn toàn hàng: tên JD, doanh nghiệp, nhãn số người chờ, đợt mong muốn, thời lượng. Thẻ chọn có viền/nền thương hiệu và trạng thái được chọn bằng chữ; điều khiển radio truy cập được bằng bàn phím. Không dùng dropdown chọn JD nữa.
- Ô tìm kiếm theo tên JD/doanh nghiệp, thực hiện trên toàn bộ kết quả server trước phân trang, không chỉ trang hiện tại. Đổi từ khóa đặt lại trang 1 và xóa lựa chọn không còn trong kết quả. Hiển thị tổng số nhu cầu theo kết quả tìm; không gắn nhãn tổng ứng viên nếu chỉ tính được một trang.
- Phân trang danh sách chỉ hiện khi có nhiều trang hoặc page > 1; trang hiện tại rỗng vẫn có lối quay lại. JD không còn người chờ vẫn hiện, không tự ẩn làm thay đổi tập kết quả bất ngờ.

## Khung ghép

- Chưa chọn nhu cầu: hiển thị lời nhắc chọn một nhu cầu ở danh sách.
- Đã chọn: hiện JD/doanh nghiệp và metadata, sau đó chọn ứng viên HIRED, chọn đợt IOC. Đợt mong muốn là gợi ý, không tự động chọn thay STAFF; thời lượng không có hiển thị “Chưa có”.
- Ứng viên chỉ có tên và định danh ứng dụng cần thiết ở tầng dữ liệu; không hiển thị UUID làm thông tin nhận diện cho người dùng. Danh sách ứng viên có phân trang, chỉ hiện nút điều hướng khi cần.
- Khi đã chọn đủ, hiện bản tóm tắt “Ứng viên → Doanh nghiệp · Đợt IOC” ngay trước nút “Ghép vào đợt IOC”. Tất cả giá trị phải còn thuộc snapshot query thành công hiện tại.
- Đang ghép: khóa thay đổi nhu cầu/lựa chọn và gửi lặp; nút ghi “Đang ghép…”. Thành công thông báo đầy đủ tên ứng viên và đợt, giữ JD/đợt, xóa ứng viên và cập nhật số chờ để tiếp tục. Lỗi giữ lựa chọn còn hợp lệ và cho thử lại.
- Nhu cầu không còn người đủ điều kiện: thông báo rõ trong khung ghép, không hiển thị biểu mẫu rỗng có vẻ đang tải.

## Lịch sử và hủy

Bảng desktop / thẻ mobile gồm tên ứng viên, JD/doanh nghiệp, tên đợt, ngày ghép, trạng thái. Bộ lọc đang phân công/đã hủy/tất cả; phân trang như hiện tại. Dialog hủy hiển thị tên người, JD và đợt, giải thích “Ứng viên vẫn thuộc đợt IOC. Task, mentor và điểm được giữ nguyên.” Nút xác nhận “Hủy phân công”. Giữ dấu vết hủy idempotent hiện có; thành công cập nhật lịch sử và số chờ.

## Dữ liệu cần bổ sung

API hiện có đủ metadata nhu cầu và ứng viên để dựng hai cột. Hai phần bổ sung được đề xuất trong phạm vi thiết kế này: tham số q cho GET /staff/internship-demands cùng query nội bộ company (lọc trước count/pagination); enrich GET /staff/internship-placements với fullName/jobTitle/companyName/batchName để lịch sử không hiển thị UUID. Dùng batch lookup hiện có, không đọc chéo schema hay đưa key ra browser. Khi không lấy được tên đợt thì dùng batchId có ý nghĩa nghiệp vụ; lỗi lấy danh tính không giả thành người không có tên. Cập nhật OpenAPI cùng thay đổi API.

## Kiểm chứng và bàn giao

Tuân thủ DESIGN.md, tái sử dụng Input/Button/Dialog và tokens sẵn có. Kiểm tra keyboard/focus/radio, loading/error/empty, tên dài, kết quả tìm nằm ngoài trang đầu, refresh làm mất lựa chọn, trang cuối rỗng, ghép liên tiếp và hủy xác nhận đúng người. Giữ các regression về phân quyền, HIRED, lỗi PM và ghép đồng thời. Chụp lại desktop/tablet/mobile vào docs/screenshots/TT-02; cập nhật PR #67 vào test. Đợt này tập trung màn STAFF; các đề xuất HR được để lại cho phạm vi sau.
