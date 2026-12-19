# UT-02 — HR xử lý đơn và STAFF theo dõi

## Validation bổ sung 04/12/2026

Khi sửa kết quả/ghi chú của vòng đã đánh giá hoặc đặt lại `PENDING`, payload phải có `reason` riêng (1–1.000 ký tự sau trim). Revision giữ nguyên actor/thời gian, kết quả và ghi chú trước/sau, đồng thời lưu lý do. `NO_SHOW` là Không tham dự; phải có nhận xét và lịch xác nhận hợp lệ đã kết thúc, không tự suy ra tham dự từ thời gian. Vòng `NO_SHOW` chặn gửi offer; đặt lại `PENDING` kèm lý do để đặt lịch đánh giá lại. Việc đặt lại không mở lại/xoá lịch đã diễn ra. Các luật áp dụng chung HR và mentor; dữ liệu cũ không có lịch hợp lệ vẫn có thể đặt lại PENDING để xử lý.

Gửi offer kiểm tra lại lịch của mọi vòng, không chỉ tin kết quả cũ. Chi tiết HR/STAFF trả `offer` hiện hành và `offerHistory` theo version giảm dần. Xem các luật ngày tháng, thu hồi/phát hành lại tại [UT-07](UT-07-offer-employment.md). Migration V13 giữ dữ liệu cũ, thêm lý do audit, NO_SHOW và các phiên bản offer; Flyway áp dụng khi cập nhật backend. Không sửa migration cũ.

## Điểm DN-06 chỉ để tham khảo

Chi tiết đơn của HR/STAFF dùng `MatchScoreCard` chung của DN-06, có dòng **“Điểm phù hợp chỉ mang tính tham khảo”**. Điểm0 hoặc cảnh báo thiếu kỹ năng bắt buộc không chặn ứng tuyển, chuyển bước, đặt lịch hay gửi offer; các policy UT-01/02/06/07 giữ nguyên.

Trường `match` giữ nguyên, thêm `matchStatus`: `AVAILABLE` có kết quả hợp lệ kể cả0%; `UNAVAILABLE` kèm `match:null` khi riêng dịch vụ điểm lỗi; `NOT_REQUESTED` cho ADMIN. JD không có kỹ năng vẫn AVAILABLE và hiện thông báo riêng. Không lưu snapshot điểm trong DB recruitment hoặc tự tính công thức ở FE.

Nút **Tải lại điểm** khi đang có kết quả, hoặc **Thử lại** khi lỗi, gọi riêng `GET /api/v1/recruitment/applications/{id}/match`. Endpoint chỉ HR/STAFF, kiểm quyền đơn trước khi chuyển tiếp JWT tới DN-06; không đọc lại identity/contact và không thay trạng thái đơn. Retry chỉ thay phần điểm, giữ input CV/vòng/ghi chú/offer đang xem hoặc nhập. Response trễ của đơn/phiên cũ bị bỏ qua. ADMIN không có khối điểm hoặc nút retry.

Lỗi mạng, timeout, upstream404/5xx, payload không hợp lệ hoặc lỗi xác thực từ DN-06 được cô lập thành UNAVAILABLE; không dùng credential khác để gọi lại. Lỗi401/403/404 của chính API UT-02 và lỗi identity/profile khác vẫn giữ xử lý chuẩn. `MATCH_CONNECT_TIMEOUT_MS` mặc định2000, `MATCH_READ_TIMEOUT_MS` mặc định5000 chỉ áp dụng cho client DN-06 (thấp hơn Axios15s); không đổi timeout các dependency khác. Không retry tự động.

Test giao diện: mở đơn ở `/hr/recruitment/{id}` hoặc `/staff/applications/{id}`, kiểm tra điểm0/78 và nhãn tham khảo; nhập thử ghi chú chuyển bước, tên vòng mới, hoặc offer đủ điều kiện rồi tải lại điểm — các input phải giữ nguyên. Với môi trường test riêng, dừng riêng company-service/DN-06, bấm tải lại điểm: chỉ khối điểm báo tạm lỗi, phần đơn/CV/vòng vẫn hiện; khởi động lại và **Thử lại** để nhận kết quả hiện hành. Nếu company-service còn phục vụ chức năng khác, không dùng việc dừng service để kết luận các thao tác phụ thuộc nó đều hoạt động: bằng chứng ở đây chỉ là lỗi matching không xoá chi tiết đã tải.

Kiểm quyền: HR công ty khác404; ADMIN đọc đơn được nhưng không gọi retry; candidate/mentor không gọi endpoint match-only UT-02. [Request mẫu](UT-02-match-advisory.http) · [Kết quả kiểm chứng](UT-02-match-advisory-verification.md).

## Chạy thử

Yêu cầu JDK 21, Maven 3.9+, Node theo `web/package.json`, PostgreSQL và các service identity, company, profile. Từ root repo:

```powershell
Copy-Item .env.example .env
docker compose --env-file .env up -d postgres mailhog mock identity-service company-service profile-service recruitment-service api-gateway
npm ci --prefix web
npm --prefix web run dev
```

Mở `/hr/recruitment` bằng HR của công ty A, `/staff/applications` bằng STAFF. MailHog hiển thị email ở cổng cấu hình trong `infra/compose.yaml`. API qua gateway dùng `/api/v1/recruitment`; [OpenAPI UT-02](ut02-openapi.yaml) mô tả request, response và lỗi. Swagger UI của service ở `/api/docs`.

UT-01 cần JD/CV thật hoặc mock contract của [UT-01](UT-01-applications.md). `MATCH_SERVICE_URL` trỏ tới owner DN-06, mặc định company-service; nếu DN-06 chưa có hoặc trả 404/503 thì chi tiết hiển thị `match:null`. Không tính điểm từ PDF. `IDENTITY_SERVICE_URL` và `RECRUITMENT_IDENTITY_SERVICE_KEY` dùng để lấy tên, email ứng viên hiện hành qua `/internal/users/{id}` hoặc batch `/internal/users/candidates/lookup`. Trong Compose, các URL và key đã nối giữa service. Nếu owner DN-06 đặt endpoint ở prefix khác, cập nhật `MATCH_SERVICE_URL` khi tích hợp.

## Quyền và luật

| Vai trò | Xem danh sách/chi tiết/CV | Chuyển bước, thêm và sửa vòng |
| --- | --- | --- |
| HR | Chỉ đơn có `companyId` bằng JWT; đoán ID công ty khác nhận 404 | Có, chỉ theo `allowedTransitions`; thêm/sửa vòng khi `INTERVIEW` |
| STAFF | Tất cả, lọc company/JD/status | Không, nhận 403 |
| ADMIN | Tất cả, lọc company/JD/status | Không, nhận 403 |
| MENTOR | Chỉ danh sách vòng được mời, không có liên hệ ứng viên hoặc CV | Chỉ nhập kết quả vòng gắn với email tài khoản khi đơn ở INTERVIEW; không chuyển bước/thêm vòng |
| CANDIDATE | Đơn của mình theo API UT-01 | Không; chỉ rút đơn theo luật UT-01 |

Trang `/admin/applications` dùng danh sách và chi tiết chỉ đọc. ADMIN không gọi điểm khớp DN-06 vì API đó chỉ nhận HR/STAFF; trường `match` là null. Trang `/mentor/reviews` gọi `GET/PUT /mentor/rounds`; recruitment lấy email mentor hiện hành qua identity nội bộ trước khi lọc theo `interviewer_email`. Đơn không thuộc mentor không xuất hiện; sửa vòng khác nhận 404. Sau UT-03, chi tiết HR trả email/phone null; HR bấm Xem liên hệ để gọi API có audit (xem [UT-03](UT-03-contact-privacy.md)). Số điện thoại trong chi tiết STAFF/ADMIN lấy từ hồ sơ HS-02 qua `GET /internal/profiles/{userId}/phone` sau khi kiểm quyền đơn, với JWT của người xem và `X-Internal-Key`; chưa có số thì trả null. Profile-service không trả thêm dữ liệu hồ sơ qua endpoint này. `RECRUITMENT_PROFILE_SERVICE_KEY` có thể ghi đè `INTERNAL_SERVICE_KEY` và phải khớp khóa của profile-service.

DN-05: recruitment-service hỏi trạng thái HR hiện hành qua `POST /internal/users/lookup` trên identity-service ở mỗi request HR. Tài khoản bị cán bộ khoá nhận `401 ACCOUNT_DISABLED` dù JWT còn hạn; identity tạm lỗi nhận 503 để không xử lý bằng trạng thái chưa xác thực. Endpoint tra ứng viên của UT-02 là `/internal/users/candidates/lookup` riêng.

Map HR: `SUBMITTED → SCREENING|REJECTED`, `SCREENING → INTERVIEW|REJECTED`, `INTERVIEW → REJECTED`. Sai cặp nhận `409 INVALID_TRANSITION`. UT-07 sở hữu API gửi offer: core transition chỉ cho `INTERVIEW → OFFER` khi có ít nhất một vòng, không vòng nào `PENDING`, vòng có `roundNo` lớn nhất `PASS`. Vòng cuối `FAIL` hoặc còn `PENDING` nhận 409. Core khoá hàng đơn trước khi kiểm và cập nhật, cũng khoá cùng hàng khi thêm/sửa vòng.

Mỗi transition thành công ghi `application_status_history` và một event `application_status_notification_outbox` trong cùng transaction. Tạo đơn `SUBMITTED` ban đầu chỉ báo HR theo UT-01. Worker tra email mới nhất từ identity khi gửi; nội dung không đưa ghi chú HR vào thư. Mỗi event có Message-ID ổn định và tối đa 5 lần thử. SMTP có tính **at-least-once**: crash sau khi SMTP nhận thư nhưng trước khi đánh dấu `SENT` có thể gửi lại cùng Message-ID. Theo dõi hàng lỗi:

```sql
SELECT id, application_id, status_history_id, attempts
FROM recruitment.application_status_notification_outbox WHERE status = 'FAILED';
```

## Dữ liệu mẫu và ảnh

Playwright fixtures `web/e2e/ut02-hr-workflow.spec.ts` và `web/e2e/ut02-staff-applications.spec.ts` cấp dữ liệu HTTP mô phỏng để demo UI độc lập DN-04/DN-06/HS-04. HR công ty A có đơn `20000000-0000-0000-0000-000000000002` của “Ứng viên A”, JD Java Developer, đi từ SUBMITTED qua SCREENING đến INTERVIEW, tạo vòng “Kỹ thuật” rồi đánh giá PASS. STAFF thấy đơn `20000000-0000-0000-0000-000000000003` của “Ứng viên B” ở INTERVIEW và lọc theo trạng thái. Fixture không ghi DB. Để demo API live, cần ứng viên, JD và CV do các service sở hữu tạo trước; không tự chèn bản ghi cross-service giả.

![HR chi tiết và vòng phỏng vấn](../screenshots/UT-02/ut02-hr-detail.png)

![STAFF danh sách đã lọc](../screenshots/UT-02/ut02-staff-list.png)

![STAFF chi tiết chỉ đọc](../screenshots/UT-02/ut02-staff-detail.png)

![ADMIN chi tiết chỉ đọc và số điện thoại](../screenshots/UT-02/ut02-admin-detail.png)

![MENTOR chấm vòng được mời](../screenshots/UT-02/ut02-mentor-reviews.png)

## Kiểm chứng

```powershell
mvn -f server/pom.xml -pl services/recruitment-service,services/identity-service -am test
npm --prefix web run type-check
npm --prefix web run lint
npm --prefix web run build
Push-Location web
npx playwright install chromium
Pop-Location
$env:NEXT_PUBLIC_CV_API_PATH='/profile/cvs'
$env:NEXT_PUBLIC_JOB_PAGE_PATH='/candidate/jobs'
npm --prefix web run test:e2e -- --workers=4
```

Test recruitment dùng Testcontainers PostgreSQL hoặc một DB kiểm thử **riêng** qua `UT01_TEST_DB_URL`, `UT01_TEST_DB_USER`, `UT01_TEST_DB_PASSWORD`; test xoá bảng recruitment giữa các case. `HrTransitionPolicyTest` phủ ma trận 7×7 status. `HrApplicationApiTest` kiểm 409/404/403 và offer gate; `InterviewRoundServiceTest` cùng test concurrency kiểm vòng/audit/khóa; `ApplicationStatusNotificationTest` kiểm event, gửi và retry; `HrApplicationReadApiTest` kiểm tổng hợp và phân quyền; `ApplicationDependencyClientsTest` kiểm HTTP identity/match. Playwright kiểm HR thao tác vòng và STAFF chỉ đọc; ảnh phía trên được chụp trong test.

Checklist nghiệm thu: SUBMITTED→INTERVIEW 409; HR công ty B xem đơn A 404; STAFF tải CV được; vòng cuối FAIL hoặc PENDING chặn offer; mỗi chuyển bước có một event email; response chi tiết có CV, ứng viên, match hiện hành, vòng và lịch sử; FE chỉ hiện nút theo `allowedTransitions`.

Trước khi merge, một thành viên nhóm review PR `[UT-02]` rồi mentor duyệt. Branch tích hợp cần xác nhận với nhóm vì mô tả task ghi `develop`, trong khi repo hiện dùng `test` và chưa có branch `develop`.

### Kiểm chứng bổ sung phân quyền 2026-11-17

`mvn -f server/pom.xml clean test`: 619 test, 0 failure/error, 1 skipped; cả 12 module SUCCESS. Frontend type-check, lint (0 error, 1 warning có sẵn ở `commitlint.config.mjs`), production build và 28/28 Playwright test đạt. Test mới kiểm ADMIN đọc nhưng không sửa, Mentor chỉ thấy/chấm vòng được mời, lấy số điện thoại sau kiểm quyền sở hữu, và hai cập nhật vòng đồng thời ghi revision theo kết quả đã commit. Review code độc lập không ghi nhận lỗi mức critical/important.


## Hồ sơ theo JD và đánh giá từng vòng (03/12/2026)

### Điều kiện thời gian đánh giá (04/12/2026)

Hai PUT cập nhật vòng HR và mentor chỉ nhận PASS/FAIL khi lịch xác nhận hiện hành có trạng thái SCHEDULED hoặc DONE và thời gian máy chủ >= endAt. Trước mốc này trả 409, không ghi kết quả/revision và không đổi lịch thành DONE. Chưa có lịch, chỉ có scheduledAt cũ hoặc lịch bị huỷ cũng trả 409. Tại đúng endAt được phép. PENDING và ghi chú vẫn được lưu theo quyền hiện hành khi đơn ở INTERVIEW. GET /recruitment/mentor/rounds bổ sung round.schedule cùng cấu trúc đã dùng cho chi tiết HR, gồm startAt, endAt, status; không suy ra endAt từ giờ bắt đầu. UI khóa kết quả và tự cập nhật điều kiện khi đến endAt; backend là nguồn quyết định cuối cùng.

`/hr/recruitment` liệt kê JD của công ty, gồm JD đóng và chưa có hồ sơ. Mỗi JD mở `/hr/recruitment/jobs/[jobId]` để xem đơn theo trạng thái, phân trang 20 dòng và quay lại từ chi tiết đúng bộ lọc. Đường dẫn cũ có `?jobId=` chuyển sang trang mới, giữ status/page.

PUT `/recruitment/applications/{id}/rounds/{roundId}` và PUT `/recruitment/mentor/rounds/{roundId}` nhận `{ "result": "PASS", "note": "Nhận xét" }`. Kết quả PASS/FAIL cho từng vòng; PENDING biểu thị chưa đánh giá hoặc đặt lại kết quả. Không nhập/hiển thị điểm phỏng vấn, không tự đổi trạng thái đơn. Score lịch sử chỉ giữ để bảo toàn dữ liệu; cập nhật result/note không đổi score cũ và revision mới giữ nguyên oldScore/newScore. Điểm phù hợp DN-06 không thay đổi.

Trường `note` của vòng (và `oldNote`/`newNote` trong revision) nhận HTML tối giản: chỉ các thẻ `p`, `br`, `strong`, `em`, `ul`, `ol`, `li`, `a` (href chỉ `http`, `https`, `mailto`; server thêm `rel`). `InterviewRoundService.saveResult` (cả đường mentor và HR) lọc HTML trước khi lưu; văn bản thuần cũ (không bắt đầu bằng thẻ) vẫn hợp lệ và được giữ nguyên. Giới hạn 2000 ký tự theo văn bản thuần, trần HTML thô 50.000 ký tự; vượt một trong hai thì HTTP 400 với message "Ghi chú vòng phỏng vấn quá dài.". Response trả chuỗi đã lọc; ghi chú rỗng (ví dụ `<p>&nbsp;</p>`) được lưu là null. Migration V19 nới `interview_rounds.note`, `interview_round_revisions.old_note` và `new_note` lên VARCHAR(50000). Nơi hiển thị cần dùng `stripHtml` hoặc `RichTextView`.


## Tìm kiếm danh sách (04/12/2026)

- `GET /companies/me/jobs?q=lap%20trinh`: tìm theo tên JD của công ty HR.
- `GET /recruitment/hr/applications?jobId=<uuid>&q=nguyen`: tìm theo tên hiện tại của ứng viên trong JD. Khi có từ khóa phải chỉ định jobId.
- q không bắt buộc, tối đa 200 ký tự; bỏ khoảng trắng thừa, không phân biệt hoa thường và dấu tiếng Việt. Tìm theo chuỗi con, kết hợp status, lọc trước phân trang để total khớp kết quả. Từ khóa rỗng giữ cách đọc phân trang hiện có.
- UI dùng Enter hoặc nút Tìm kiếm, lưu q trên URL và về trang 1 khi tìm. jdQ giữ từ khóa danh sách JD khi mở danh sách ứng viên. ReturnTo giữ nguyên q và jdQ khi quay lại từ chi tiết hồ sơ.
- Tên ứng viên do identity-service cung cấp, lookup theo từng lô tối đa 100 người trong tập đơn đã được lọc theo company/JD/status; không tìm qua dữ liệu công ty khác. Tìm có từ khóa đọc tập dữ liệu trong phạm vi rồi chuẩn hóa bằng Java để nhất quán giữa PostgreSQL/H2, tương tự bảng tuyển dụng hiện có.


Kiểm chứng tìm kiếm: clean test company-service/recruitment-service và module phụ thuộc: 722 test đạt. Nhóm JD/ứng viên 10 E2E đạt, kiểm tra lại cùng UT-01 tracking với cấu hình local /jobs: 14 đạt. Lượt E2E toàn dự án có 282 đạt, 20 bỏ qua và 2 lỗi kỳ vọng đường dẫn /candidate/jobs do process test chưa nhận cấu hình local /jobs; cả hai đã qua khi chạy lại với đúng cấu hình. Production build và TypeScript đạt; lint 0 lỗi, 1 cảnh báo có sẵn ở commitlint.config.mjs. Rà soát độc lập không có phát hiện cần sửa.

## Chọn người phỏng vấn

HR lấy danh sách HR đang hoạt động trong công ty qua \`GET /api/v1/companies/me/interviewers\`. Khi tạo vòng, \`POST /api/v1/recruitment/applications/{id}/rounds\` nhận \`{ "name": "Kỹ thuật", "interviewerId": "<UUID>" }\`, cùng \`scheduledAt\` tùy chọn. Recruitment kiểm tra quyền trên đơn trước khi xác minh ID với company-service. HR không còn đủ điều kiện trả 409. Phản hồi vòng vẫn có \`interviewerEmail\` lấy từ tài khoản đã xác minh để phục vụ lịch và thông báo.
