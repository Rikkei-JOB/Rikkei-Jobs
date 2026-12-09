# Thiết kế hồ sơ theo JD và kết quả phỏng vấn

Ngày: 2026-12-03. Người dùng đã duyệt thiết kế trong cuộc trò chuyện.

## Mục tiêu và phạm vi

HR vào Hồ sơ ứng tuyển sẽ thấy danh sách JD gồm tên vị trí, trạng thái tuyển dụng và tổng số hồ sơ. Bấm JD mở trang ứng viên riêng, lọc theo trạng thái và phân trang; bấm ứng viên mở hồ sơ chi tiết. Quay lại phải giữ JD, bộ lọc và trang đang xem. Bao gồm JD đã đóng và JD chưa có ứng viên; có bộ lọc trạng thái JD.

Mỗi vòng phỏng vấn chỉ nhập Đạt / Không đạt; Chờ kết quả dành cho vòng chưa đánh giá. Giữ ghi chú và lịch sử sửa. Không tự chuyển trạng thái đơn từ kết quả vòng. Bỏ mọi nhập, hiển thị và tổng hợp điểm phỏng vấn ở HR, mentor và các nơi dùng chung. Điểm cũ lưu nguyên trong dữ liệu nhưng không dùng tiếp. Điểm khớp JD và điểm đánh giá kỹ năng ngoài phỏng vấn nằm ngoài phạm vi.

## Các cách đã cân nhắc

1. Trang riêng cho từng JD: đường dẫn rõ ràng, dễ xử lý nhiều hồ sơ và giữ ngữ cảnh. Người dùng đã chọn cách này.
2. Bung ứng viên dưới từng JD: ít chuyển trang nhưng khó theo dõi danh sách dài. Không chọn.

## Quyết định kỹ thuật do người lập kế hoạch đề xuất

- Dùng Next.js, React Query, Spring Boot và API hiện có; không thêm thư viện.
- `/hr/recruitment` liệt kê JD; `/hr/recruitment/jobs/[jobId]` liệt kê đơn; giữ `/hr/recruitment/[id]` cho chi tiết để tránh phá liên kết cũ.
- JD và hồ sơ mỗi trang 20 dòng; dùng tham số URL cho trạng thái và trang. Chuyển bộ lọc sẽ về trang 1.
- Tổng hồ sơ là số đơn, gồm đơn đã rút và các lần ứng tuyển lại; không đếm số người duy nhất. Đây là cách khớp dữ liệu danh sách hiện tại.
- Mở rộng thống kê hiện có bằng `totalApplications`, giữ nguyên counts 6 trạng thái phục vụ màn khác. Không lấy tổng bằng cộng counts hiện tại vì thiếu WITHDRAWN.
- API sửa vòng dùng result/note; không tiếp nhận điểm mới. Khi sửa kết quả không thay đổi score cũ trong DB. Lịch sử cũ và điểm cũ không bị xoá.
- Giữ khả năng đưa kết quả về PENDING của luồng sửa hiện tại; PENDING là chưa có quyết định, không phải lựa chọn đánh giá thứ ba.
- Dùng chuẩn DESIGN.md và quy tắc Next.js trong web/AGENTS.md. Trạng thái tải, lỗi, rỗng và quyền HR được xử lý như màn hiện có.

## Ràng buộc và tiêu chí chấp nhận

JD ngoài công ty hoặc không tồn tại không được hiển thị thông tin hay lẫn với JD hợp lệ có 0 hồ sơ. Cache phân biệt người dùng và JD. Thống kê lỗi phải hiện chưa tải được, không giả thành 0. Không để yêu cầu chậm từ JD trước ghi đè JD đang xem. Đường dẫn quay lại chỉ nhận đường dẫn nội bộ hợp lệ.

Không chuyển ứng viên giữa JD, không thay đổi CV snapshot, không làm lại pipeline, offer hay lịch phỏng vấn. Không xoá cột score hoặc chạy migration phá dữ liệu.
