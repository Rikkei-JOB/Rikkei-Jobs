# UT-03: Tích hợp bảo vệ liên hệ vào DN-03

Ngày: 2026-12-02. Trạng thái: người dùng đã duyệt thiết kế ngày 2026-12-02. Phương án 1 đã được chọn.

## Mục tiêu và hiện trạng

HR xin mở và xem liên hệ ngay từ luồng tìm ứng viên DN-03; mọi lần backend trả liên hệ thành công đều có nhật ký. PR vào `test`, tiêu đề `[UT-03] Tích hợp bảo vệ liên hệ vào tìm ứng viên`.

Nhánh test đã có migration V9, ContactAccessService, API yêu cầu/duyệt/xem liên hệ/nhật ký, CandidateContactPanel, màn STAFF và lịch sử ứng viên. DN-03 có trang `/hr/jobs/[id]/candidates`, hai tab Gợi ý và Quan tâm nhưng chưa gắn thao tác liên hệ. Đây là phần tích hợp và kiểm chứng, không xây lại UT-03.

## Phương án đã cân nhắc

1. Tái sử dụng UT-03, bổ sung vào DN-03: được người dùng chọn. Giữ một nơi quyết định quyền và ghi nhật ký; thay đổi ít, cần kiểm chứng response DN-03 và cache NT-16.
2. Xây lại UT-03: không chọn vì trùng endpoint, migration và màn đã tồn tại, tăng nguy cơ lệch quyền.

## Quy tắc đã chốt với người dùng

- Email liên hệ là email đăng nhập từ identity-service; phone từ profile-service. Mỗi lần xem lấy giá trị hiện tại, không lấy bản sao lúc nộp đơn hoặc lúc STAFF duyệt.
- Có bất kỳ đơn nào vào JD công ty là đủ quyền, kể cả WITHDRAWN/REJECTED. APPROVED request cấp quyền toàn công ty, không hết hạn, không giới hạn HR tạo yêu cầu.
- Quyền đã có không mất khi hồ sơ chuyển riêng tư. Nếu có cả hai căn cứ, nhật ký ghi APPLICATION.
- Email/phone trong danh sách và chi tiết HR luôn null hoặc không có trường đó. Chỉ GET `/candidates/{userId}/contact` trả liên hệ thật và phải ghi nhật ký thành công trước khi trả response.
- Đổi email/phone không làm mất quyền. Màn HR đang mở không tự cập nhật; Xem lại lấy dữ liệu mới và tạo log mới.

## Thiết kế tích hợp FE

Đề xuất của người thiết kế: giữ thẻ DN-03 gọn, dưới thông tin ứng viên hiện `Liên hệ: đã ẩn` và nút `Liên hệ`. Bấm mở một dialog riêng cho ứng viên đó, ở ngay trang tìm ứng viên. Dialog dùng CandidateContactPanel hiện có, nhận userId và jobId của JD đang xem. Chỉ mount panel cho dialog đang mở để tránh một request trạng thái cho mỗi thẻ.

Áp dụng giống nhau ở Gợi ý và Quan tâm. Trong dialog:

- Chưa có quyền: Xin mở liên hệ; form dùng JD hiện tại và nhập lý do, không phải chọn lại JD. RequestContactDialog hiện có được tái sử dụng; kiểm tra focus và Escape khi mở dialog lồng nhau.
- PENDING: chờ STAFF duyệt, nút Kiểm tra trạng thái; không gửi trùng.
- REJECTED: hiện lý do và cho gửi lại.
- Đã có quyền: Xem liên hệ; chỉ bấm nút này mới gọi contact. Sau khi hiện dữ liệu có Xem lại và lời nhắc mỗi lần xem đều ghi nhật ký.
- Tải/lỗi: trạng thái riêng, Thử lại kiểm tra quyền không gọi contact. Không tự retry/prefetch contact. Chặn double click trong khi đang gửi.

Dialog đóng, đổi ứng viên, JD, tab, bộ lọc/phân trang làm mất ngữ cảnh thẻ, hoặc đổi phiên đăng nhập/công ty thì xóa liên hệ khỏi state; response cũ không được điền vào người/phiên mới. Mở lại chỉ đọc metadata quyền, muốn thấy liên hệ phải chủ động xem lại. Trạng thái quyền cập nhật sau yêu cầu thành công, 409 hoặc 403 do quyền thay đổi. Quyền backend luôn là quyết định cuối cùng.

Thao tác Liên hệ không kích hoạt shortlist, lời mời hoặc điều hướng thẻ. Không đổi điều kiện DN-03 để mời ứng tuyển. Dialog có tên ứng viên, JD ngữ cảnh, nút đóng, label rõ, trả focus về nút mở, thao tác bàn phím, responsive desktop/tablet/mobile theo DESIGN.md. Không nạp liên hệ vào cache danh sách/shortlist của NT-16 hoặc persisted store.

Chi tiết đơn và trang liên hệ riêng tiếp tục dùng panel chung. Màn STAFF duyệt và log, màn ứng viên xem lịch sử tái sử dụng; chỉ sửa nếu kiểm chứng phát hiện thiếu so với tiêu chí nghiệm thu.

## BE, DB và API

Recruitment tiếp tục sở hữu ContactAccessService, ContactRequestService, CandidateContactService và hai bảng hiện có. Không thêm migration khi schema đã đáp ứng yêu cầu. Chỉ bổ sung migration mới nếu kiểm chứng có thiếu ràng buộc cụ thể; không sửa V9 đã áp dụng.

Không thay contract DN-03 để trả liên hệ hay đưa email/phone vào cache NT-16. Rà soát search, shortlist, chi tiết đơn, board/drawer, lịch phỏng vấn và offer dành cho HR, gồm DTO lồng nhau. Endpoint self của ứng viên và API nội bộ có xác thực service không thuộc response HR cần che. Nếu có đường lộ, sửa DTO/mapping ở backend.

Giữ GET contact-access chỉ trả metadata. POST contact-requests xác minh JD thuộc công ty và ứng viên công khai khi chưa có quyền. PENDING duy nhất theo company/user, lý do trim 1–2000 ký tự; gửi lại sau REJECTED giữ lịch sử. STAFF review chỉ xử lý PENDING và chống duyệt đồng thời bằng cơ chế hiện có.

GET contact: xác thực HR/công ty -> xác định accessVia -> lấy email đăng nhập/phone hiện tại -> commit một log -> trả contact. Thiếu quyền trả 403 CONTACT_LOCKED. Lookup hoặc commit log lỗi không trả liên hệ. Phone chưa cập nhật được phép null. Không log cho đọc trạng thái, danh sách, yêu cầu hoặc lỗi. Không có expiry, revoke hay deduplicate theo ngày.

Logs chỉ chứa ID công ty/HR/ứng viên, via và timestamp; không lưu email/phone. Một log chứng minh server đã phục vụ dữ liệu, không chứng minh người dùng đã đọc được response. Cache-Control no-store cho contact; không tự gửi lại khi kết quả mạng không rõ, lần bấm xem tiếp theo là một request mới và có thể sinh log mới.

Tệp CV, cover letter và nội dung tự do có thể chứa liên hệ ứng viên tự ghi; nhiệm vụ này bảo vệ trường JSON có cấu trúc, không sửa nội dung tệp.

## Kiểm chứng và nghiệm thu

1. HR chưa đủ quyền: contact 403, không log; search/shortlist và các response HR được rà soát không có liên hệ thật, kể cả khi đủ quyền.
2. Ứng viên nộp JD A: HR A xem được, HR B không; HR khác trong A cũng được; WITHDRAWN/REJECTED vẫn đủ quyền.
3. HR xin từ Gợi ý và Quan tâm -> STAFF duyệt -> HR kiểm tra trạng thái và xem ngay trên trang DN-03 -> ứng viên thấy đúng công ty trong lịch sử. Kiểm thêm chờ, từ chối, gửi lại và JD sai công ty.
4. Hai lần xem thành công tăng hai log, đúng actor/company/user/via; có hai căn cứ ưu tiên APPLICATION. Lookup/audit lỗi không lộ dữ liệu.
5. Cập nhật email đăng nhập và phone trong DB test qua workflow hiện có hoặc fixture kiểm thử: quyền giữ nguyên, lần xem tiếp trả giá trị mới; log không chứa giá trị cũ/mới. Không sửa dữ liệu local thật để chuẩn bị test.
6. Không gọi contact khi tải thẻ, mở dialog, đổi tab hay kiểm tra trạng thái; đóng/mở lại không giữ dữ liệu, response trễ/đổi phiên không lộ sang ứng viên khác. Chặn double click và kiểm tra focus dialog lồng nhau.
7. Backend chạy test module bị ảnh hưởng và boundary privacy; frontend type-check, lint, build, E2E DN-03 + UT-03, ảnh 1440/768/390. Bàn giao kết quả và PR vào test, không tự merge.

## Phần giao người triển khai

Tên component dialog, chi tiết bố cục theo design system, tổ chức fixture/test, cách phân chia commit và truy vấn kiểm chứng. Tái sử dụng thư viện hiện có, không thêm service hay framework mới. Thiết kế này bổ sung thiết kế UT-03 ngày 2026-11-26; thay phạm vi cũ chưa có DN-03, các quy tắc không sửa giữ nguyên.
