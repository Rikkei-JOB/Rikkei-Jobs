# TT-01 — Kết quả thực tập IOC trong hồ sơ

Ngày: 2026-12-05. Trạng thái: người dùng đã duyệt thiết kế và kế hoạch; triển khai trên feature/TT-01-ioc-internships.

## Mục tiêu và phạm vi

Đồng bộ kết quả PM từ mock thành thông tin thực tập, một dự án Portfolio IOC cho mỗi đợt và bằng chứng kỹ năng xác minh. Hiển thị cả kỳ chưa chốt điểm. Tái sử dụng NT-05, HS-01, HS-03 trong profile-service; không tạo luồng đồng bộ hoặc nguồn bằng chứng thứ hai.

Giao diện TT-01 chỉ là khối đọc cơ bản trên hồ sơ cá nhân và hồ sơ công khai. TT-03 phụ trách giao diện hoàn chỉnh. Không thêm chức năng ghép thực tập, nghiệm thu hoặc sửa điểm bởi ứng viên.

## Các hướng đã cân nhắc

1. Chỉ chiếu external_records PM hiện có: ít thay đổi nhưng NT-05 bỏ kỳ chưa có finalScore, không đáp ứng việc hiển thị kỳ đang diễn ra.
2. Mở rộng NT-05 để lưu mọi kỳ hợp lệ vào internships, chỉ đưa kỳ đã chốt vào bằng chứng: dùng chung lịch chạy, transaction và khóa hồ sơ; cần truyền thêm dữ liệu PM chưa chốt đến bước ghi.

Người dùng chọn hướng 2 và đồng ý hiển thị kỳ đang diễn ra, chỉ tạo bằng chứng sau khi có điểm hợp lệ. Không gọi mock riêng từ GET hồ sơ.

## Hiện trạng và ràng buộc

- NT-05 lấy đủ LMS/EXAM/PM rồi mới ghi; một nguồn lỗi giữ dữ liệu lần thành công gần nhất. Có MANUAL, NIGHTLY, ON_OPEN và khóa skill_profile_states theo ứng viên.
- external_records có score, score_max, recorded_at bắt buộc; không dùng điểm 0 giả cho kỳ chưa chốt. HS-01 chuẩn hóa score / score_max * 100.
- PM hiện dùng batchId làm source_code; cần chuyển sang mã đề tài cho các bản ghi TT-01.
- Portfolio có UNIQUE(user_id, internship_id). IOC cho phép ứng viên sửa role, description, visible và thứ tự/ảnh theo API sẵn có.
- HS-03 có dự án seed tạm cho candidate1 với internshipId cố định, phải chuyển tiếp có chủ đích.

## Dữ liệu và định danh

Tạo migration mới, không sửa migration đã áp dụng:

- internships: id UUID PK, user_id, batch_id, batch_name, group_name, topic_name, topic_code, mentor_email, start_date, end_date, final_score nullable, synced_at. UNIQUE(user_id, batch_id). Điểm cuối kỳ hợp lệ thuộc [0,10]; ngày kết thúc có thể chưa có.
- internship_tasks: id UUID PK, internship_id FK, external_task_id, title, accepted_score nullable, accepted_at nullable. UNIQUE(internship_id, external_task_id). FK có ON DELETE CASCADE. Task có accepted_at hợp lệ được tính là đã nghiệm thu; accepted_score không tự xác nhận nghiệm thu.
- portfolio_projects bổ sung cờ ioc_role_customized mặc định false. PUT IOC khi role thực sự thay đổi đặt cờ true, kể cả sửa thành rỗng. Đồng bộ chỉ cập nhật role mặc định nếu cờ false.

Mở rộng contract mock bằng topicCode ổn định và taskId ổn định. Giữ endpoint hiện có và các field cũ. Seed đề tài Java Backend với topicCode JAVA_BACKEND, ánh xạ PM tới Java, Spring Boot, SQL; trọng số theo convention HS-01, không chia điểm cho số kỹ năng. Không suy luận kỹ năng từ chuỗi topicName. Mã đề tài chưa có mapping vẫn hiện kỳ và Portfolio, chưa có bằng chứng.

Quyết định đề xuất của thiết kế: response PM hợp lệ phải có batchId; kỳ thiếu topicCode vẫn lưu, nhưng chưa cấp bằng chứng; task thiếu taskId bị bỏ qua có ghi log, không ghép theo title. Fixture chuẩn được bổ sung đủ mã. Cập nhật contract, consumer tests và tài liệu mock cùng thay đổi.

## Luồng đồng bộ

1. NT-05 tiếp tục lấy đủ ba nguồn trước khi ghi. Truyền thêm danh sách PM gốc đã kiểm tra cấu trúc sang bước apply; không nới điều kiện score bắt buộc của external_records.
2. Trong transaction và khóa hồ sơ hiện có, upsert internships theo user_id/batch_id; giữ nguyên id. Từ PM payload đã nhận, cập nhật thông tin kỳ, task và Portfolio. Có thể dùng payload external_records PM để chiếu/backfill kỳ đã chốt sẵn có; kỳ chưa chốt lấy từ danh sách PM của cùng lần fetch.
3. Task upsert theo external_task_id; với từng kỳ xuất hiện trong response thành công, danh sách tasks là snapshot đầy đủ: xóa các task không còn trong snapshot. Danh sách sai cấu trúc làm lần sync thất bại, không coi là rỗng. Số task nghiệm thu là count accepted_at khác null.
4. Mỗi kỳ có topic_name không rỗng có một Portfolio source IOC: name = topic_name; role mặc định = “Thực tập sinh – <group_name>”; cập nhật ngày và tên từ nguồn. Không ghi đè description, visible, sort_order, media, role đã tùy chỉnh. Kỳ chưa có đề tài vẫn hiện trong khối IOC, hoãn tạo Portfolio đến khi có đề tài.
5. Kỳ có finalScore hợp lệ và topicCode: upsert bản ghi PM theo source_key cũ <lmsUserId>:<batchId>, chuyển source_code sang topicCode, score thang 10, score_max=10, verified=true. recorded_at ưu tiên acceptedAt hợp lệ mới nhất, rồi endDate. Nếu cả hai chưa có, dùng thời điểm đồng bộ đầu tiên ghi nhận điểm hợp lệ; các lần sync sau giữ mốc này khi nguồn vẫn thiếu ngày để không làm mới giả tuổi bằng chứng. Đây là quyết định kỹ thuật của agent sau rà soát. Gọi recomputeSkills một lần sau các thay đổi để HS-01 tạo/cập nhật bằng chứng thang 100; không tự tạo bằng chứng song song.
6. Kỳ đã chốt bị rút finalScore về null: lưu điểm kỳ là null, đánh dấu external_record PM tương ứng verified=false để recompute loại bằng chứng cũ. Điểm sai định dạng/ngoài [0,10] làm sync thất bại, không coi là rút điểm. Kỳ thiếu topicCode không cấp bằng chứng mới và vô hiệu hóa bằng chứng PM cũ tương ứng.
7. Giữ quy tắc manual_overrides của NT-05: điểm nguồn trong internships phản ánh mock; bằng chứng dùng điểm đã được STAFF override nếu có. Override không biến kỳ chưa chốt thành kỳ đã chốt. UI STAFF tiếp tục hiển thị nguồn và override như hiện tại; tài liệu giải thích trường hợp hai điểm khác nhau.
8. Flush và recompute trong cùng transaction; lỗi ghi ở bất kỳ bước nào rollback cả dữ liệu mới. sync_runs tiếp tục phản ánh thành công/thất bại; counts cũ vẫn đếm external_records, không đổi nghĩa âm thầm.

Quyết định đề xuất: không tự xóa kỳ thực tập hoặc Portfolio chỉ vì kỳ vắng trong response; TT-01 chưa có hợp đồng xóa kỳ. Response rỗng cho ứng viên mới trả danh sách rỗng. Không tạo job đồng bộ thứ hai.

## Chuyển tiếp dữ liệu hiện có

- Dừng tạo dự án IOC seed tạm mới từ ProfileDemoDataSeeder.
- Khi candidate1 đồng bộ đợt IOC-JB-2026-09 lần đầu, nhận diện đúng dự án seed bằng internshipId cố định và chủ sở hữu LMS. Dùng lại internship UUID này cho kỳ tương ứng nếu không xung đột; không ghép bằng tên dự án. Giữ project ID, media, thứ tự và các chỉnh sửa.
- Với dự án seed cũ, role khác giá trị seed “Backend Developer” được coi là tùy chỉnh; giữ description và visible. Các dự án khác không được nhận diện là seed thì không tự sửa liên kết.
- Những bản ghi PM cũ được chuyển source_code theo topicCode khi đồng bộ thành công tiếp theo; recompute dọn bằng chứng từ mapping cũ. Không sửa trực tiếp bằng chứng LMS/EXAM/MENTOR.

## API và quyền xem

GET /api/v1/profiles/me/internships: ứng viên đăng nhập đọc toàn bộ kỳ của mình; dùng cơ chế ON_OPEN của NT-05 hiện có nếu cần, không gọi mock đồng bộ chặn GET.

GET /api/v1/profiles/{userId}/internships: người xem đã đăng nhập; chủ hồ sơ xem được dữ liệu của mình, người khác chỉ xem hồ sơ PUBLIC, còn lại 404 theo HS-03. Không có token trả 401. TT-01 không mở quyền đặc biệt cho HR/STAFF đọc hồ sơ riêng.

Response là danh sách: id, batchId, batchName, groupName, topicName, mentorEmail, startDate, endDate, finalScore nullable, acceptedTaskCount, syncedAt. Sắp xếp startDate mới nhất trước, ngày null cuối, dùng id phá hòa. Không trả task chi tiết hay payload PM. API có dữ liệu rỗng trả 200 [] khác với lỗi quyền/truy xuất.

## Giao diện cơ bản

Tái sử dụng DESIGN.md, component và pattern hồ sơ hiện có. Mỗi kỳ hiện đợt, nhóm, đề tài, mentor, thời gian, điểm /10 và số task nghiệm thu. Thiếu điểm hiện “Chưa có”; không suy ra nhãn “Đang diễn ra” chỉ từ việc thiếu điểm vì kỳ đã kết thúc có thể chưa chốt.

Tách trạng thái đang tải, lỗi tải và danh sách rỗng “Bạn chưa có thông tin thực tập IOC”. Lỗi không giả thành rỗng. Hiển thị lần đồng bộ gần nhất để giải thích dữ liệu nền; theo cơ chế refresh hồ sơ sẵn có, không thêm polling vô hạn. Khối chỉ đọc, không có nút nhập/sửa dữ liệu PM. Người xem hồ sơ công khai tuân thủ quyền API.

## Nghiệm thu và kiểm chứng

1. candidate1 có đúng 1 kỳ, finalScore 8.5, 3 task nghiệm thu; Portfolio dùng tên đề tài và role mặc định nếu chưa sửa.
2. Đồng bộ hai lần, cả tuần tự và đồng thời: không trùng internships, tasks, Portfolio hoặc bằng chứng; ID ổn định.
3. Đổi finalScore 8.5 thành 9: điểm kỳ thành 9, bằng chứng liên quan thành 90 trước tổng hợp, không nhân thang hai lần. Skill score tổng hợp có thể khác do nguồn khác/trọng số/thời gian.
4. candidate2 chưa thực tập: API [] và trạng thái rỗng đúng.
5. Kỳ chưa chốt: kỳ/task/Portfolio vẫn có, finalScore null, không có bằng chứng PM đã xác minh. Khi chốt điểm mới tạo bằng chứng; rút điểm loại bằng chứng cũ.
6. Đổi topicCode: kỹ năng cũ không còn bằng chứng từ kỳ này, kỹ năng mới nhận bằng chứng đúng. Thiếu mapping không làm mất thông tin kỳ.
7. Sửa role, description, visible, thứ tự/ảnh rồi sync: giữ chỉnh sửa; đổi nhóm cập nhật role tự động chỉ khi chưa tùy chỉnh.
8. Task đổi tên không nhân đôi; task bị bỏ khỏi snapshot không còn được đếm. API nguồn lỗi hoặc snapshot sai không xóa dữ liệu cũ.
9. Tài khoản khác không đọc được kỳ của hồ sơ riêng; hồ sơ PUBLIC xem được theo quy tắc HS-03.
10. Kỳ có điểm nhưng không có acceptedAt/endDate vẫn tạo bằng chứng với recorded_at fallback ổn định; sync lại không đổi mốc này.
11. Dữ liệu seed chuyển tiếp giữ project ID và media; restart không tạo lại dự án seed tạm. Manual override điểm tiếp tục được tôn trọng.

Chạy các kiểm thử tích hợp profile-service liên quan sync/skills/Portfolio và API mới; kiểm tra contract mock, typecheck/lint frontend và kiểm chứng UI desktop/mobile theo DESIGN.md. Ghi lệnh và kết quả thực tế vào tài liệu TT-01 khi triển khai.

## Bàn giao triển khai

Nhánh feature/TT-01-ioc-internships tạo từ test mới nhất; PR vào test, tiêu đề bắt đầu [TT-01], commit theo Conventional Commits. Không sửa nhánh UT-02 hiện đang checkout ngoài việc lưu bản thiết kế chờ chuyển sang nhánh TT-01.

Các chi tiết kỹ thuật topicCode/taskId, cờ role tùy chỉnh, snapshot task, quy tắc rút điểm và giữ kỳ vắng trong response đã được duyệt trong bản thiết kế này. Khi triển khai, agent bổ sung bảo vệ snapshot thiếu taskId: vẫn bỏ qua task thiếu mã nhưng không dùng snapshot không đủ định danh để xóa các task đã biết. Bản ghi PM task seed candidate1 có sourceRef chính xác IOC-JB-2026-09-task-api cũng ngừng xác minh khi đồng bộ kỳ thật, tránh tính hai nguồn cho cùng kỳ demo. Không thay các bằng chứng PM khác hoặc LMS/EXAM/MENTOR.

Builder được quyết định tên lớp/DTO, cách tổ chức repository, số migration kế tiếp, chỉ mục bổ sung theo truy vấn thực tế và cơ chế refresh phù hợp pattern hồ sơ sẵn có. Trước khi sửa HTTP API, đọc các skill Postman áp dụng; trước khi sửa UI, đọc DESIGN.md và tài liệu Next.js local theo web/AGENTS.md.
