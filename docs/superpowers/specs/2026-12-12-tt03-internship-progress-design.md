# TT-03 — Chi tiết kết quả thực tập IOC

Ngày: 2026-12-12. Trạng thái: người dùng đã duyệt toàn bộ bản thiết kế, gồm các đề xuất kỹ thuật và phạm vi công khai nhận xét, trong chat. Nhánh feature/TT-03-internship-progress; PR dự kiến vào test, tiêu đề bắt đầu [TT-03].

## Mục tiêu và phạm vi

Ứng viên và người xem hồ sơ thấy bằng chứng thực tập từ lms-pm; HR theo dõi tiến độ của thực tập sinh được phân công cho công ty mình. Làm đủ DB, BE, FE, seed, OpenAPI và tài liệu nghiệm thu.

Người dùng đã chọn: trang công khai /p/{token} có thẻ IOC và xem được task đã nghiệm thu; biểu đồ theo tuần bắt đầu thứ Hai, múi giờ Asia/Ho_Chi_Minh, gồm tuần không có task; điểm trung bình task tách điểm cuối kỳ; mở rộng TT-01/TT-02 thay vì tạo bản sao dữ liệu.

Không thêm luồng nhập/sửa task, sửa điểm, nghiệm thu, job đồng bộ hoặc ghép/hủy placement mới. TT-01/NT-05 tiếp tục sở hữu đồng bộ PM. Không suy ra điểm cuối kỳ từ trung bình task. Thiếu điểm cuối kỳ luôn hiện đúng “Đang thực tập”, kể cả đã qua endDate, theo tiêu chí TT-03.

## Các phương án

1. Mở rộng TT-01/TT-02: profile-service sở hữu kỳ/task/tổng hợp; recruitment-service kiểm tra placement và công ty; assessment-service cung cấp nhận xét đúng kỳ. Tái sử dụng nguồn dữ liệu và quyền hiện có, có thêm lời gọi nội bộ. Người dùng đã chọn.
2. Bảng đọc riêng sao chép tiến độ/nhận xét: giảm truy vấn khi đọc nhưng thêm cơ chế đồng bộ và nguy cơ lệch dữ liệu. Không chọn vì quy mô TT-03 chưa cần.

## Hiện trạng có ảnh hưởng

- profile-service có internships, internship_tasks, UNIQUE(user_id,batch_id); accepted_at khác null mới được tính nghiệm thu. Điểm task nullable.
- InternshipService đang đếm task trong Java; InternshipProgressService cũng tính trung bình trong Java. TT-03 chuyển thống kê dùng chung sang truy vấn tổng hợp DB, tránh hai công thức.
- TT-02 giới hạn HR ở placement PLACED của công ty mình. Mỗi ứng viên tối đa một placement PLACED trên toàn hệ thống.
- CvService.publicProfile hiện lấy Portfolio IOC visible, không phải bản ghi kết quả thực tập. API /profiles/{userId}/internships yêu cầu đăng nhập; không thể gọi trực tiếp từ trang token ẩn danh.
- DG-01 evaluations có context, user_id, batch_id UUID, status, overall_comment, submitted_at. Mã đợt PM trong TT-01/TT-02 là chuỗi, ví dụ IOC-JB-2026-09. Chưa có ánh xạ hai định danh.
- Gateway hiện chỉ route chính xác /companies/me/interns sang recruitment-service. Phải thêm /companies/me/interns/** trước route companies tổng quát.
- ProfileSecurityConfig hiện chỉ permitAll GET /profile/public/*; cần mở chính xác GET /profile/public/*/internships/* cho chi tiết token, không mở toàn bộ /profiles/**.

## Quyền truy cập và công khai

1. Chính chủ đã đăng nhập xem mọi kỳ của mình. Người khác xem hồ sơ PUBLIC theo quy tắc TT-01. Sai quyền hoặc kỳ không thuộc userId trả 404.
2. Trang /p/{token} kiểm tra token và trạng thái PUBLIC ở backend cho cả danh sách và chi tiết. Token không tồn tại trả 404; hồ sơ bị rút công khai không trả dữ liệu kỳ/task, giữ hành vi visible=false của response hồ sơ hiện có. Endpoint chi tiết trả 404 khi token không còn quyền. Cache-Control: no-store; không dùng cache chia sẻ theo userId cho response token.
3. Quyết định kỹ thuật đề xuất: trên trang token, chỉ công khai kỳ có Portfolio IOC liên kết visible=true, giữ lựa chọn ẩn dự án của HS-03; không cần dự án phải được chọn vào một CV cụ thể vì HS-04 hiện không lọc như vậy. Không trả UUID chủ hồ sơ, LMS ID, email/điện thoại mentor hoặc ứng viên. Hiển thị mentor bằng tên do identity nội bộ tra theo email, thiếu tên hiện “Chưa có thông tin mentor”. Hồ sơ đăng nhập giữ mentorEmail như TT-01.
4. HR gọi /companies/me/interns/{userId}: lấy companyId từ JWT; bắt buộc có placement PLACED thuộc công ty, rồi chỉ đọc đúng (userId,batchId) của placement. hr2 xem thực tập sinh công ty A trả 404 dù hồ sơ ứng viên PUBLIC. Không coi quyền đọc hồ sơ PUBLIC là quyền quản lý thực tập. Placement CANCELLED không cấp quyền chi tiết. HR chưa liên kết công ty giữ 403 theo TT-02.
5. Trang HR xem hồ sơ PUBLIC hiển thị các thẻ theo quyền hồ sơ hiện có. Nếu hồ sơ chưa PUBLIC, chỉ trang chi tiết thực tập sinh của công ty được xem dữ liệu kỳ đã phân công; không mở toàn bộ hồ sơ riêng tư.

## DB và quy tắc thống kê

Không tạo bảng sao chép tiến độ. Migration mới ở profile-service thêm index có điều kiện trên internship_tasks(internship_id, accepted_at) WHERE accepted_at IS NOT NULL nếu EXPLAIN cho thấy phù hợp; không sửa migration cũ.

Truy vấn tổng hợp theo internship_id và giới hạn owner/batch ở tầng service:

- acceptedTaskCount = COUNT(*) FILTER (WHERE accepted_at IS NOT NULL).
- provisionalScore = AVG(accepted_score) FILTER (WHERE accepted_at IS NOT NULL AND accepted_score IS NOT NULL), làm tròn HALF_UP hai chữ số, thang 10. Không có điểm hợp lệ trả null, UI “Chưa có điểm”. Điểm 0 hợp lệ, không được coi là thiếu.
- Tuần dùng date_trunc('week', accepted_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date, trả weekStart dạng YYYY-MM-DD và acceptedTaskCount. Đếm mỗi task hiện có một lần theo accepted_at hiện tại, không phải lịch sử thao tác nghiệm thu.
- Khoảng biểu đồ: từ tuần chứa startDate, hoặc tuần có task đầu nếu thiếu startDate; đến tuần chứa endDate của kỳ đã có finalScore, hoặc ngày hiện tại của kỳ chưa chốt. Mở rộng hai đầu để chứa mọi task đã nghiệm thu nếu ngày nguồn nằm ngoài khoảng. Nếu endDate thiếu ở kỳ đã chốt, dùng task cuối hoặc startDate; nếu thiếu mọi mốc, biểu đồ rỗng. Mốc kết thúc không trước mốc bắt đầu; kỳ tương lai chưa có task trả biểu đồ rỗng. Bổ sung 0 cho các tuần trong khoảng, không suy diễn 0 khi nguồn lỗi/chưa đồng bộ.
- Có thể tạo khoảng tuần ở service từ các nhóm DB; FE không tự tính lại. Summary, bảng task và biểu đồ dùng cùng snapshot transaction REPEATABLE_READ của profile-service. Tổng các cột bằng acceptedTaskCount.
- Bảng task chỉ trả accepted_at khác null, sắp acceptedAt giảm dần rồi id để ổn định; mỗi task gồm id, title, acceptedScore nullable, acceptedAt. Danh sách task phân trang page=1, size=20 tối đa 100 theo quy ước; thống kê bao phủ toàn kỳ, không chỉ trang đang xem.

TT-02 batch progress dùng cùng truy vấn tổng hợp, không tải mọi entity task và không tạo N+1 theo số thực tập sinh.

## Liên kết nhận xét DG-01

Quyết định kỹ thuật đề xuất: assessment-service sở hữu bảng ánh xạ internship_batch_links(evaluation_batch_id UUID PRIMARY KEY, pm_batch_id VARCHAR(100) NOT NULL UNIQUE). Không có FK xuyên schema/service. Giữ nguyên batchId UUID của DG-01, không đổi kiểu API cũ, không hash hay ép mã PM thành UUID.

Seed dev/test thêm ánh xạ UUID đợt đánh giá cố định với mã PM và phiếu mẫu qua luồng DG-01 hợp lệ. Cấu hình production bổ sung ánh xạ bằng migration/SQL có kiểm tra, tài liệu ghi rõ; TT-03 không tạo UI quản lý ánh xạ. Không tự ánh xạ dữ liệu cũ theo tên, userId, hay thời gian; kỳ chưa có mapping trả UNLINKED và UI “Chưa liên kết nhận xét cho đợt này”.

API nội bộ assessment nhận userId và pmBatchId, chỉ lấy phiếu context=INTERNSHIP, status=SUBMITTED, đúng user và UUID đợt được ánh xạ. Trả danh sách nhận xét chung overallComment không rỗng, mới nhất trước theo submittedAt rồi evaluationId; không tự chọn một mentor để bỏ các phiếu hợp lệ khác. Chỉ trả tên mentor, overallComment, submittedAt; không đưa điểm tiêu chí hoặc email vào projection TT-03. Phiếu DRAFT, INTERVIEW, kỳ khác bị loại.

Đề xuất về phạm vi công khai: nhận xét chung SUBMITTED đúng kỳ được xem cùng chi tiết thực tập trên ba bề mặt, gồm trang token; không công khai toàn bộ phiếu DG-01. Đây là quyết định cần người dùng duyệt cùng bản thiết kế, vì trao đổi trước mới chốt rõ việc công khai task.

Trạng thái mentorFeedback: AVAILABLE (có thể items rỗng), UNLINKED, UNAVAILABLE. Assessment timeout/lỗi trả UNAVAILABLE, không giả thành không có nhận xét; task/điểm vẫn đọc được. Dùng timeout hữu hạn, service authentication theo pattern hiện có; không tạo vòng gọi ngược profile-service khi tra nhận xét nội bộ.

## API và hợp đồng response

Endpoint bên ngoài đều có prefix /api/v1. Các đường dẫn dưới đây lược prefix cho dễ đọc.

- Giữ GET /profiles/me/internships và /profiles/{userId}/internships; bổ sung trường cần cho thẻ theo kiểu additive: provisionalScore, verifiedSource='lms-pm', status=IN_PROGRESS khi finalScore null, COMPLETED nếu có điểm. verifiedSource xác nhận nguồn đồng bộ, không có nghĩa kỳ đã hoàn thành.
- GET /profiles/{userId}/internships/{id}?page=1&size=20: JWT, áp dụng quyền hồ sơ và ràng buộc owner/id. Trả chi tiết kỳ, summary, weeklyAcceptedTasks, tasks dạng PageResponse, mentorFeedback và syncedAt. Chủ hồ sơ dùng cùng endpoint với userId phiên đăng nhập.
- GET /companies/me/interns/{userId}?page=1&size=20: HR, trả placementId, fullName, jobTitle, batchId và progress. progressStatus theo TT-02: AVAILABLE, NOT_SYNCED, UNAVAILABLE. Chưa có snapshot đúng kỳ trả 200 với progress=null và NOT_SYNCED; profile-service lỗi trả 200 với progress=null và UNAVAILABLE, UI có thử lại. Quyền placement phải kiểm tra xong trước khi gọi nguồn dữ liệu; lỗi truy vấn quyền không được chuyển thành 200.
- Mở rộng response GET /profile/public/{token} hiện có bằng trường iocInternships tóm tắt đúng quyền token; giữ nguyên internships Portfolio để tương thích.
- GET /profile/public/{token}/internships/{id}?page=1&size=20: ẩn danh qua token, trả projection công khai của cùng chi tiết; kiểm tra lại PUBLIC và Portfolio visible ở mỗi request. Không chuyển token thành quyền xem mọi kỳ của user.
- Endpoint nội bộ profile cung cấp chi tiết theo đúng userId/batchId cho recruitment; assessment cung cấp nhận xét theo userId/pmBatchId. Service key/token kiểm tra ở backend theo pattern đã có, không chỉ permitAll ở security và không đưa secret ra FE.

Profile detail: metadata kỳ (id,batchId,batchName,groupName,topicName,mentor theo quyền,startDate,endDate,finalScore,status,verifiedSource,syncedAt), summary {acceptedTaskCount,provisionalScore}, weeklyAcceptedTasks [{weekStart,acceptedTaskCount}], tasks {items,total,page,size}, mentorFeedback {status,items:[{mentorName,overallComment,submittedAt}]}.

404 không phân biệt sai owner, sai kỳ và không có quyền. Validation UUID/page/size sai trả 400; thiếu JWT ở endpoint bảo vệ trả 401; sai role HR trả 403. Với profile/token, lỗi truy vấn DB thực sự trả lỗi 5xx, không giả thành rỗng. Lỗi riêng assessment chỉ ảnh hưởng mentorFeedback.

## Giao diện

Tái sử dụng DESIGN.md, tokens và components hiện có. Builder đọc Next.js local docs theo web/AGENTS.md trước khi sửa UI. Không thêm thư viện biểu đồ nếu component/dependency hiện có đáp ứng.

Phác thảo nội dung để duyệt chức năng, chưa chốt bố cục pixel:

```text
Thực tập IOC                    [Đã xác thực từ lms-pm]
IOC Java Backend 09/2026
Đề tài: Hệ thống đặt lịch phòng họp
Mentor: <tên hoặc email theo quyền>
Điểm cuối kỳ: 8,5 / 10           3 task nghiệm thu
[Xem task đã nghiệm thu]

Chi tiết: điểm TB task 8,50 / 10 | điểm cuối kỳ 8,5 / 10
Tên task                         Điểm       Ngày nghiệm thu
API đặt phòng...                 9 / 10     25/09/2026
Nhận xét mentor: <các nhận xét đã gửi đúng kỳ>
[Trang trước] [Trang sau]

Cổng doanh nghiệp > Thực tập sinh > <họ tên>
Đợt / đề tài / mentor / điểm / trạng thái đồng bộ
Task nghiệm thu theo tuần: [biểu đồ cột, gồm tuần 0]
Bảng task + phân trang + nhận xét mentor
```

Thẻ dùng chung trên hồ sơ ứng viên, hồ sơ PUBLIC mà HR xem, trang token. Mở chi tiết theo pattern hiện có (drawer/dialog hoặc route), có focus/keyboard đúng; chỉ gọi chi tiết khi người dùng mở. Cổng HR thêm thao tác “Xem chi tiết” ở danh sách /hr/interns, trang chi tiết /hr/interns/{userId}.

Hiển thị điểm null khác điểm 0; nhãn “Đang thực tập” không thay thế điểm trung bình task. Task thiếu điểm hiện “Chưa có điểm”. Phân biệt tải, rỗng, lỗi, chưa đồng bộ và dữ liệu không khả dụng. Hiển thị syncedAt để giải thích độ trễ của snapshot PM. Không gọi PM trực tiếp khi GET hoặc thêm polling vô hạn.

Biểu đồ cột có nhãn tuần theo ngày bắt đầu, số task nguyên, tooltip và mô tả văn bản/bảng số liệu tương đương cho người dùng bàn phím/trình đọc màn hình. Mobile không ép toàn bộ bảng rộng vào viewport; dùng pattern responsive theo DESIGN.md.

## Seed và nghiệm thu

Seed TT-03 dev/test chạy lặp lại an toàn, tái sử dụng tài khoản TT-02 và luồng sync TT-01; không thay đổi nghĩa fixture TT-01 đang được kiểm thử. Dữ liệu bổ sung dùng script/fixture dành riêng TT-03, không ghi đè snapshot PM mà lần sync sau sẽ xóa.

1. Baseline candidate1: IOC-JB-2026-09, finalScore 8.5; 3 task điểm 9,8,8.5, TB 8.50. Tuần 21/09,05/10,19/10 mỗi tuần 1 task; tuần còn lại trong khoảng 07/09–26/10 là 0. Tổng biểu đồ 3.
2. Kỳ chưa chốt của ứng viên được ghép công ty: finalScore null; UI cả ba nơi hiện “Đang thực tập”; vẫn có task/điểm tạm.
3. Fixture bổ sung task đã nghiệm thu chưa có điểm, task có điểm nhưng chưa nghiệm thu, task điểm 0: kiểm chứng count/AVG đúng và bảng chỉ có task nghiệm thu.
4. Biên tuần: timestamp Chủ nhật UTC nhưng thứ Hai ở Việt Nam phải vào tuần mới. Các test dùng clock cố định để biểu đồ ổn định.
5. Nhận xét SUBMITTED đúng kỳ hiện; DRAFT, INTERVIEW, user khác, kỳ khác không hiện. Không mapping khác với assessment lỗi.
6. hr1 xem đúng thực tập sinh của công ty A thành công; hr2 xem người đó 404 ngay cả khi hồ sơ PUBLIC. Placement CANCELLED 404. Ứng viên có nhiều kỳ chỉ trả kỳ PLACED cho HR.
7. Token hợp lệ xem thẻ/task của Portfolio visible; token sai, hồ sơ rút PUBLIC, hoặc ẩn Portfolio không đọc được chi tiết. Không lộ email/điện thoại ở response token.
8. ID kỳ không thuộc userId trả 404; tổng hợp không đổi khi phân trang task; tổng biểu đồ bằng tổng nghiệm thu. Kỳ không task có bảng rỗng và số 0 thật khi snapshot đã đồng bộ.
9. Kiểm chứng UI desktop/tablet/mobile, trạng thái tải/lỗi/rỗng, thao tác mở/đóng và phân trang; TT-01/TT-02 và HS-04 không hồi quy.

## Triển khai và bàn giao

Sau khi duyệt thiết kế, dùng writing-plans để lập kế hoạch theo DB -> API/quyền -> FE -> kiểm chứng. Đọc skill API phù hợp trước sửa contract. Chạy test backend liên quan profile/recruitment/assessment và gateway, frontend typecheck/lint, E2E nghiệm thu và mock contract nếu sửa fixture.

PR vào test có tiêu đề [TT-03], cách chạy, thứ tự migration/seed/sync, tài khoản mẫu và kết quả kỳ vọng, ánh xạ UUID đợt đánh giá với mã PM, OpenAPI cho endpoint mới và thay đổi additive, ảnh màn hình hồ sơ cá nhân/trang token/HR gồm biểu đồ và trạng thái đang thực tập. Chỉ ghi kiểm tra đã chạy thực tế. Không tự merge PR.

Builder quyết định tên DTO/class, số migration kế tiếp, cách đặt test, component biểu đồ trong stack sẵn có và chi tiết layout theo DESIGN.md. Các quyết định kỹ thuật đề xuất trong tài liệu phải được người dùng duyệt cùng tài liệu trước triển khai.
