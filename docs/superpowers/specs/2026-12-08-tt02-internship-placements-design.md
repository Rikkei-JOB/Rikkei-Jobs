# TT-02 — Ghép thực tập sinh với doanh nghiệp và đợt IOC

Trạng thái: người dùng đã duyệt toàn bộ thiết kế ngày 2026-12-08, gồm các đề xuất kỹ thuật dưới đây. Nhánh `feature/TT-02-internship-placements`, PR vào `test`.

## Mục tiêu

Doanh nghiệp đăng JD thực tập; STAFF ghép ứng viên đã HIRED vào đợt IOC; HR theo dõi thực tập sinh được phân công cho công ty mình. Tái sử dụng DN-02, UT-07, TT-01 và mock lms-pm.

Không triển khai rút thành viên IOC, sửa task/mentor/điểm, hoặc điều phối học tập trên PM. Không coi HIRED tự động là đã được ghép thực tập.

## Các phương án

1. Hủy chỉ liên kết doanh nghiệp: giữ nguyên thành viên và dữ liệu học tập IOC. Ít phụ thuộc, phù hợp mock hiện có. Người dùng đã chọn.
2. Hủy cả thành viên IOC: cần hợp đồng API xóa và quy tắc bảo toàn tiến độ; không chọn trong TT-02.

Ghép dùng lời gọi PM đồng bộ trước khi lưu placement, đúng yêu cầu không lưu khi mock lỗi. Không dùng hàng đợi/outbox vì sẽ thay đổi nghĩa thành công của API. PM và DB không có transaction chung: chấp nhận phục hồi bằng thử lại, không tuyên bố rollback PM khi DB lỗi.

## Quyết định đã được người dùng đồng ý

- PR vào `test`.
- Hủy đổi trạng thái thành CANCELLED, lưu người/thời điểm hủy, giữ thành viên IOC và dữ liệu học tập.
- HR chỉ xem placement PLACED của công ty mình; STAFF có thể xem lịch sử đã hủy.
- Hủy lại thành công mà không đổi dấu vết hủy ban đầu.
- Ứng viên bị hủy trở lại hàng chờ khi vẫn HIRED và không có placement đang hoạt động.
- Ghép lại cùng đợt: chỉ PM trả 409 với code ALREADY_MEMBER mới được coi là bảo đảm thành viên thành công; lỗi khác không lưu placement.
- Điểm tạm là trung bình cộng accepted_score của task có accepted_at và accepted_score, thang 10, làm tròn hai chữ số. Không có điểm đủ điều kiện trả null và hiển thị “Chưa có điểm”. Task nghiệm thu chưa có điểm vẫn được đếm.

## Dữ liệu và quyền sở hữu

company-service tiếp tục sở hữu jobs. JobType.INTERNSHIP đã tồn tại; thêm preferred_batch nullable (mã đợt mong muốn, không bắt buộc ghép đúng đợt đó), duration_weeks nullable (số nguyên dương), cập nhật DTO tạo/sửa/đọc JD và form liên quan.

Đề xuất đặt internship_placements trong recruitment-service để cùng chủ sở hữu application HIRED, tránh sao chép trạng thái ứng tuyển. Các service trao đổi qua API nội bộ có xác thực theo pattern repo, không đọc trực tiếp schema của nhau.

Placement gồm id UUID, job_id UUID, user_id UUID, application_id UUID, batch_id chuỗi mã PM, status PLACED/CANCELLED, placed_by UUID, placed_at UTC, cancelled_by UUID nullable, cancelled_at UTC nullable. Giữ bản cũ khi ghép lại, không tái sử dụng dấu vết cũ.

Quy tắc do người thiết kế đề xuất, chờ duyệt cùng tài liệu: mỗi ứng viên tối đa một placement PLACED trên toàn hệ thống; muốn chuyển công ty/đợt phải hủy trước. Unique index có điều kiện trên user_id khi PLACED và khóa ứng viên khi ghép để chống hai STAFF thao tác đồng thời. Không giữ khóa riêng trong bộ nhớ ứng dụng.

profile-service cung cấp projection tiến độ nội bộ theo danh sách cặp userId/batchId: mentorEmail, batchName, acceptedTaskCount, provisionalScore, syncedAt. Không áp dụng quyền xem hồ sơ công khai thay cho quyền HR trên placement. Không trả task chi tiết hoặc kỳ khác. Chưa có snapshot TT-01 thì mentor/điểm/thời điểm null, số task 0, đánh dấu chưa đồng bộ. Lỗi service tiến độ phải hiển thị rõ dữ liệu không khả dụng, không giả thành 0.

## API

Tất cả endpoint công khai dưới `/api/v1`, JWT, lỗi `{code,message}`, phân trang page=1/size=20 tối đa 100 theo repo.

- GET /staff/internship-demands: STAFF; JD INTERNSHIP APPROVED, metadata doanh nghiệp/đợt mong muốn/thời lượng, số ứng viên HIRED chưa có placement PLACED. Giữ cả JD có số chờ bằng 0.
- GET /staff/internship-demands/{jobId}/candidates: STAFF; danh sách phân trang ứng viên HIRED đủ điều kiện cùng applicationId, userId, fullName. Endpoint bổ sung cần thiết cho thao tác chọn ứng viên.
- GET /staff/internship-placements: STAFF; danh sách phân trang lọc status/jobId/userId, phục vụ quản lý và lịch sử hủy.
- POST /staff/internship-placements {jobId,userId,batchId}: STAFF; trả 201 placement. Chưa có đơn HIRED đúng JD trả 409. JD sai loại/chưa APPROVED hoặc ứng viên đang có placement trả 409. Thiếu/sai dữ liệu trả 400, tài nguyên không có trả 404.
- POST /staff/internship-placements/{id}/cancel: STAFF; trả 200 placement CANCELLED, lặp lại trả cùng trạng thái. Không gọi API rút PM.
- GET /companies/me/interns: HR; chỉ placement PLACED mà JD thuộc công ty liên kết tài khoản đăng nhập, không nhận companyId tùy ý từ client. Trả tên, placementId, batchId/batchName, mentorEmail, acceptedTaskCount, provisionalScore và syncedAt.

Danh mục đợt: đề xuất thêm GET /staff/internship-batches và mock GET /pm/batches để có nguồn chọn đợt hợp lệ; phải cập nhật docs/mock-contract.md trước implementation, giữ nguyên 11 endpoint cũ. Không đưa service key ra frontend. Phương án này là đề xuất kỹ thuật chưa được người dùng chọn riêng.

## Thứ tự ghép và xử lý lỗi

1. Xác thực STAFF, validate request, kiểm tra JD, khóa phạm vi ứng viên và kiểm tra lại application HIRED/placement đang hoạt động.
2. Tra lmsUserId qua nguồn identity nội bộ; không dùng UUID user làm LMS ID.
3. Backend gọi POST /pm/batches/{batchId}/members, body chỉ {lmsUserId}, kèm X-Service-Key và timeout hữu hạn.
4. Chỉ nhận thành công khi response đúng batchId/lmsUserId, hoặc lỗi chính xác 409 ALREADY_MEMBER. Trường hợp thứ hai hỗ trợ ghép lại và phục hồi lần trước PM thành công nhưng DB chưa commit.
5. Lưu placement và commit. Timeout, mất kết nối hoặc 5xx PM trả 503 EXTERNAL_UNAVAILABLE, không lưu. PM 404 trả 400 với thông báo mã đợt/tài khoản không hợp lệ; lỗi PM khác không được coi là thành công.

Nếu PM nhận nhưng phản hồi bị mất, request hiện tại vẫn thất bại và không lưu; thử lại có thể phục hồi nhờ ALREADY_MEMBER. Unique index vẫn là hàng rào cuối cùng chống ghép trùng. Giữ thời gian chờ PM ngắn vì transaction đang khóa ứng viên.

## Giao diện

STAFF có màn “Ghép thực tập”: nhu cầu và số chờ, chọn ứng viên và đợt, nút Ghép, danh sách placement/lịch sử. Hủy mang nhãn “Hủy phân công doanh nghiệp”, giải thích ứng viên vẫn thuộc IOC. Thành công cập nhật số chờ và danh sách; thất bại giữ lựa chọn để thử lại, không hiển thị ghép thành công trước response.

HR thay nguồn HIRED hiện tại bằng API placement, bảng tên/đợt/mentor/số task nghiệm thu/điểm tạm, thể hiện dữ liệu chưa đồng bộ. Các màn có loading, rỗng, lỗi/thử lại, chống submit lặp và responsive theo DESIGN.md.

## Nghiệm thu và bàn giao

Kiểm tra đủ các tiêu chí gốc: chưa HIRED 409 và không gọi PM; ghép thành công đúng LMS ID/batch; tắt mock 503 và DB không có placement; hr1 chỉ thấy công ty A. Bổ sung test ghép đồng thời, hủy lặp, ghép lại, PM thành công/DB thất bại/thử lại, PM lỗi khác ALREADY_MEMBER, tính điểm bỏ qua null, khớp đúng user+batch và service tiến độ lỗi.

Seed dev/test có hai công ty, ứng viên HIRED và chưa HIRED, đợt có/chưa thành viên, placement bị hủy và task có/không điểm. Không sửa fixture hiện tại làm hỏng TT-01. OpenAPI cập nhật endpoint công khai và hợp đồng nội bộ mới; PR draft vào test gồm cách chạy, migration/config, dữ liệu mẫu, bằng chứng kiểm tra và ảnh desktop/tablet/mobile.

## Những lựa chọn đã được duyệt cùng thiết kế

Người dùng đã chốt hủy và điểm tạm, sau đó duyệt thiết kế gồm: một placement hoạt động mỗi ứng viên, recruitment-service sở hữu placement, danh mục đợt từ mock GET /pm/batches và các endpoint hỗ trợ STAFF. Bước tiếp theo là kế hoạch triển khai; chưa viết code sản phẩm.
