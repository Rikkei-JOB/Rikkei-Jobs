# DT-04 · Cán bộ theo dõi đào tạo bổ sung theo lớp và khoá

| Mục | Giá trị |
| --- | --- |
| Mã task | DT-04 |
| Service | `learning-service` (8084) qua `api-gateway` (8080); lấy lớp/khoá từ `profile-service` (8082) bằng endpoint nội bộ; tên kỹ năng từ danh mục của `profile-service` |
| Frontend | `/staff/upskilling` ("Đào tạo bổ sung"), mục menu của vai trò STAFF |
| Phụ thuộc | DT-01 (`gap_results`, mục tiêu), DT-02 (`enrollments`), DT-03 (`learning_paths`, DTO `LearningPath`) |
| OpenAPI | [dt04-openapi.yaml](dt04-openapi.yaml) (4 endpoint của learning-service) |
| Request mẫu | [DT-04.http](DT-04.http) (có kết quả chạy thật ngày 2026-12-20) |
| Dữ liệu mẫu | [scripts/dt04/seed.sql](../../scripts/dt04/seed.sql) |
| Thiết kế | [spec DT-04](../superpowers/specs/2026-12-20-dt-04-upskilling-tracking-design.md) |

## 1. Mục tiêu

Cán bộ (STAFF) cần biết ứng viên nào đang học bù, thuộc lớp và khoá nào, đang thiếu kỹ năng gì và học đến đâu, để can thiệp theo cả lớp thay vì mở từng hồ sơ. DT-04 gồm:

- **Bốn endpoint chỉ cho STAFF**: danh sách (có lọc, phân trang), tổng hợp, xuất Excel, xem lộ trình đã lưu của một ứng viên.
- **Màn "Đào tạo bổ sung"**: thẻ số tổng, biểu đồ cột top kỹ năng thiếu, bảng có lọc, ngăn kéo xem lộ trình chỉ đọc, nút Xuất Excel.
- **Bản sao cohort** (`candidate_cohorts`) trong learning-service để lọc theo lớp/khoá bằng một truy vấn gộp.

Ngoài phạm vi: không tính lại khoảng thiếu hay `readiness` cho cả lớp (chỉ đọc ảnh chụp `gap_results`); cán bộ không sửa mục tiêu, không ghi danh hộ, không đổi lộ trình; ADMIN không nằm trong phạm vi (ADMIN gọi nhận 403); không đồng bộ khi ứng viên đổi lớp ở LMS. Không sửa mock và không đổi `docs/mock-contract.md`, `docs/conventions.md`.

## 2. Cơ sở dữ liệu

Schema `learning`, migration `V6__candidate_cohorts.sql`, chạy được trên PostgreSQL và H2.

| Bảng | Cột | Ghi chú |
| --- | --- | --- |
| `candidate_cohorts` | `user_id` (PK), `full_name`, `class_code`, `course_name`, `synced_at` | Chỉ mục `idx_candidate_cohorts_class_course (class_code, course_name)`. Không có khoá ngoại liên service |

**Vì sao là bản sao.** Họ tên, lớp, khoá nằm ở `profile.candidate_profiles` (profile-service), còn ghi danh và khoảng thiếu nằm ở schema `learning`. Mỗi service có thể trỏ DB riêng nên không JOIN chéo được. Cách gọi profile lấy danh sách rồi lọc trong bộ nhớ không cho phân trang và xuất Excel gộp, nên learning-service giữ một bản sao đồng bộ khi ghi danh.

**Đồng bộ.**

- Mỗi lần ứng viên ghi danh thành công (`EnrollmentServiceImpl.enroll`), learning-service gọi profile-service rồi cập nhật hoặc chèn dòng cohort (update trước, insert nếu 0 dòng). Gọi profile lỗi thì ghi danh vẫn thành công, chỉ log WARN.
- Endpoint nội bộ của profile-service: `GET /internal/profiles/{userId}/cohort` trả `{fullName, classCode, courseName}`, bảo vệ bằng header `X-Internal-Key` (`INTERNAL_SERVICE_KEY`, mặc định dev `dev-internal-key`), không đi qua gateway. Thiếu hoặc sai khoá thì 401; không có hồ sơ thì 404.
- `EnrollmentRefreshJob` bù cohort cho mọi người có ghi danh mà chưa có dòng cohort (kể cả đã `COMPLETED`), chạy độc lập với vòng đồng bộ LMS (xem mục 10 về lịch chạy).

## 3. API

Qua gateway `http://localhost:8080/api/v1` (route `/api/v1/staff/upskilling` và `/api/v1/staff/upskilling/**` tới learning-service). Vai trò: `STAFF`. Thành công trả thẳng DTO, lỗi là `{code, message}` tiếng Việt. Chi tiết ở [dt04-openapi.yaml](dt04-openapi.yaml).

| Endpoint | Thành công | Lỗi chính |
| --- | --- | --- |
| `GET /staff/upskilling` | 200 `{items, total, page, size}`; mỗi item: `candidate {userId, fullName}`, `classCode`, `courseName`, `target {type,id,name}` (có thể null), `missingSkills [{skillId, name, gap}]`, `enrollments [{course {lmsCourseId, name}, progress, score, status}]`, `readiness` (có thể null) | 400 `BAD_REQUEST` (status, skillId, page, size sai), 503 |
| `GET /staff/upskilling/summary` | 200 `{learningCount, completedCount, topMissingSkills [{skillId, name, candidateCount}]}` (tối đa 5) | 503 khi danh mục kỹ năng lỗi |
| `GET /staff/upskilling/export` | 200 `.xlsx`, header `Content-Disposition`, `X-Export-Rows` | 400 bộ lọc sai hoặc vượt 5000 ứng viên |
| `GET /staff/upskilling/{userId}/learning-path` | 200 `LearningPath` (DTO DT-03); `uncovered` luôn `[]`, `radar` và `synced` luôn `null` | 400 `userId` không phải UUID, 404 `NOT_FOUND` chưa có lộ trình |

Mọi endpoint còn có 401 (thiếu token) và 403 (HR, CANDIDATE, ADMIN; hoặc `MUST_CHANGE_PASSWORD`).

**Tham số của danh sách và xuất Excel** (xuất dùng cùng bốn bộ lọc, không có `page`/`size`):

| Tham số | Ý nghĩa |
| --- | --- |
| `courseName` | Tên khoá của ứng viên. **Khớp đúng toàn bộ chuỗi, không phân biệt hoa thường; không khớp một phần** |
| `classCode` | Mã lớp. Cùng cách khớp như `courseName` |
| `status` | `ENROLLED`, `IN_PROGRESS` hoặc `COMPLETED`: ứng viên có ít nhất một ghi danh ở trạng thái đó |
| `skillId` | UUID kỹ năng: ứng viên đang thiếu kỹ năng đó ở mục tiêu hiện hành |
| `page`, `size` | `page` từ 1 (mặc định 1), `size` mặc định 20, tối đa 100 |

Ví dụ thật về cách khớp (DT-04.http 2.3, ngày 2026-12-20): `courseName=Frontend React` ra 3 ứng viên, còn `courseName=Frontend` hoặc `courseName=React` đứng một mình ra **0**; `courseName=java backend` (thiếu "fresher") cũng ra 0. Người dùng gõ tên chưa đủ sẽ không thấy gì.

**Header của `export`** (đã chạy thật qua gateway, kèm `Origin: http://localhost:3000`, xem DT-04.http 4.1): `Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `Content-Disposition: attachment; filename="upskilling-20261220.xlsx"`, `X-Export-Rows: 10`, `Access-Control-Expose-Headers: Content-Disposition, X-Export-Rows`. Gateway chuyển đủ ba header này tới client. Nút xuất ở frontend vẫn có tên file dự phòng `upskilling-YYYYMMDD.xlsx` khi thiếu `Content-Disposition` (kiểm bằng e2e có API giả, mục 10).

## 4. Quy tắc

- **`readiness`** = (đạt × 200 + tổng) / (2 × tổng), chia nguyên (làm tròn nửa lên); `đạt` là số kỹ năng có `gap = 0` của mục tiêu hiện hành, `tổng` là số kỹ năng của mục tiêu. Ví dụ ứng viên 01: đạt 4 trên 8 thì 50.
- **`missingSkills`** chỉ gồm dòng `gap > 0` của **mục tiêu hiện hành** (nối `candidate_targets`); ảnh chụp của mục tiêu cũ bị bỏ qua. Xếp `gap` giảm dần.
- **Bộ lọc `skillId`** chỉ tính mục tiêu hiện hành: ReactJS ra 2 người (08, 09), không có người 07 dù người 07 còn dòng `gap_results` của mục tiêu Frontend cũ.
- **Bộ lọc `status`** lọc **ứng viên**, nhưng mỗi dòng vẫn hiện đủ mọi ghi danh của ứng viên đó.
- **Ứng viên chưa có mục tiêu hoặc chưa có ảnh chụp phân tích** vẫn được liệt kê: `target` và `readiness` là `null`, `missingSkills` rỗng (giao diện hiện "Chưa đặt mục tiêu" và "Chưa có phân tích").
- **Thứ tự**: họ tên, rồi `userId` (thứ tự chữ theo collation của cơ sở dữ liệu). Excel dùng cùng bộ lọc và cùng thứ tự với bảng.
- **Giới hạn xuất 5000 ứng viên**: đúng 5000 vẫn xuất, 5001 trở lên trả 400 (không cắt âm thầm). Ô Excel bắt đầu bằng `=`, `+`, `-`, `@` luôn là ô chuỗi.
- **Summary**: `learningCount` = số ứng viên có ít nhất một ghi danh `ENROLLED`/`IN_PROGRESS`; `completedCount` = số ứng viên có ghi danh và mọi ghi danh đều `COMPLETED`; `topMissingSkills` = đếm ứng viên khác nhau có `gap > 0`, giảm dần, hoà thì theo tên không phân biệt hoa thường, cắt còn 5. Summary không nhận bộ lọc và không phụ thuộc bảng đang lọc. Danh mục kỹ năng lỗi thì 503.
- **Lộ trình của cán bộ** chỉ đọc: không đồng bộ ghi danh, không gọi LMS hay profile-service, không ghi DB; `readiness.current` lấy từ ảnh chụp gần nhất, `null` nếu chưa có hoặc mục tiêu hiện hành đã khác lộ trình.

## 5. Dữ liệu mẫu

`scripts/dt04/seed.sql` nạp 10 ứng viên giả (UUID `d4000000-…`), chỉ dùng cho dev/test, **không** nằm trong `db/migration`. Chạy sau khi learning-service đã chạy migration V1 đến V6 (cần V2 vị trí mẫu và V4 ánh xạ khoá học). Idempotent: nạp hai lần không lỗi, không nhân đôi.

```bash
docker exec -i rikkei-postgres psql -U postgres -d <tên DB> -v ON_ERROR_STOP=1 -f - < scripts/dt04/seed.sql
```

Số kỳ vọng (chép từ chú thích đầu seed.sql; đã đối chiếu với kết quả chạy thật ở mục 6):

| Hạng mục | Giá trị |
| --- | --- |
| Tổng ứng viên | 10 |
| Theo lớp | `JAVA-2026-01` 4 (01-04); `JAVA-2026-02` 3 (05-07); `FE-2026-01` 3 (08-10) |
| Theo khoá | "Java Backend Fresher" 7; "Frontend React" 3 |
| Theo trạng thái ghi danh | `ENROLLED` 3 (02, 05, 06); `IN_PROGRESS` 4 (01, 03, 06, 08); `COMPLETED` 7 (01, 02, 04, 06, 07, 09, 10) |
| Theo kỹ năng thiếu | Spring Boot 5 người; SQL 4; ReactJS 2 (08, 09) |
| `readiness` (01 đến 09) | 50, 63, 63, 75, 63, 75, 88, 57, 71; người 10 chưa có mục tiêu nên `null` |
| Summary | `learningCount` 6, `completedCount` 4 |
| Top 5 kỹ năng thiếu | Spring Boot 5, SQL 4, REST API 3, Clean code 2, Kiểm thử phần mềm 2 |
| Số dòng sau khi nạp | `candidate_cohorts` 10, `enrollments` 15, `candidate_targets` 9, `gap_results` 72, `learning_paths` 1, `learning_path_steps` 3 |

Ca đặc biệt trong seed: người 06 có họ tên 80 ký tự; người 07 còn `gap_results` của mục tiêu cũ (phải bị bỏ qua); người 10 chưa đặt mục tiêu; người 01 có lộ trình ACTIVE 3 bước (Spring Boot `DOING`, SQL `TODO`, Docker `TODO`).

## 6. Ví dụ nghiệm thu

Số liệu dưới đây là **kết quả chạy thật ngày 2026-12-20** ghi trong [DT-04.http](DT-04.http), trên stack thật (Postgres, mock 9000, identity, profile, company, learning, gateway), DB riêng `rikkei_dt04_run`, dữ liệu seed ở mục 5. Mỗi dòng trỏ tới số request trong `.http`.

| Ca | Request | Kết quả thật |
| --- | --- | --- |
| Không lọc | 2.1 | `total` 10; readiness từng người đúng bảng seed; người 10: `target` null, `readiness` null, `missingSkills` rỗng |
| Lọc lớp | 2.2 `classCode=JAVA-2026-01` | `total` 4, cả 4 hàng đúng lớp; `JAVA-2026-02` 3, `FE-2026-01` 3 |
| Lọc tên khoá | 2.3 `courseName=Frontend React` | `total` 3; `Frontend` hoặc `React` một mình: 0 |
| Lọc trạng thái | 2.4 `status=COMPLETED` | `total` 7; `ENROLLED` 3 |
| Lọc kỹ năng thiếu | 2.5 Spring Boot / Clean code | 5 người (01-05) / 2 người (08, 09), không có người 07 |
| Kết hợp lọc | 2.6 `classCode=JAVA-2026-01&status=ENROLLED` | `total` 1 (Phạm Ngọc Bảo Châu) |
| Phân trang | 2.7 `page=2&size=4` | `{total:10, page:2, size:4}`, 4 hàng |
| Tham số sai | 2.8, 2.9, 2.10 | 400 `BAD_REQUEST` (status, skillId, `size=101`, `page=0`) |
| Summary | 3.1 | `learningCount` 6, `completedCount` 4, top 5 khớp bảng seed, đúng thứ tự đồng hạng |
| Xuất Excel | 4.1 | 200, `X-Export-Rows: 10`, 1 hàng tiêu đề + 10 hàng dữ liệu; đủ ba header qua gateway |
| Xuất có lọc | 4.2 | `X-Export-Rows: 1` cùng bộ lọc 2.6; `classCode=FE-2026-01` ra 3 hàng, khớp 2.2 |
| Lộ trình | 5.1 / 5.2 / 5.3 | 200 (ứng viên 01: ACTIVE, 3 bước, `readiness {atStart 38, current 50}`, `uncovered []`, `radar` null, `synced` null) / 404 `NOT_FOUND` (ứng viên 02 và 10) / 400 |
| Phân quyền | 6.1 đến 6.9 | HR và CANDIDATE gọi cả bốn endpoint đều 403 `FORBIDDEN`; không token thì 401 |

**Chưa chạy thật trên stack** (có ghi trong `.http`): xuất khi vượt 5000 ứng viên trả 400 (chỉ có test `UpskillingExportApiTest#rejectsOver5000With400` và `#exactly5000Allowed`); lọc `status=IN_PROGRESS` riêng (số 4 là theo seed, không chạy riêng); danh mục kỹ năng lỗi trả 503 (chỉ có test `UpskillingApiTest#catalogDownReturns503`, `UpskillingExportApiTest#catalogDownReturns503`).

## 7. Giao diện

Trang `/staff/upskilling` (tiêu đề "Đào tạo bổ sung"), nằm trong nhóm thả xuống "Thực tập & đào tạo" của menu STAFF (cùng "Ghép thực tập"). Gồm:

- **Thẻ số tổng**: đang học (`learningCount`), đã hoàn thành (`completedCount`).
- **Biểu đồ cột** top kỹ năng thiếu (`topMissingSkills`).
- **Bảng ứng viên** có bộ lọc Lớp, Khoá, Trạng thái, Kỹ năng thiếu và phân trang. Bộ lọc và trang nằm trong URL (`classCode`, `courseName`, `status`, `skillId`, `page`), đổi bộ lọc thì về trang 1. Ô chữ (lớp, khoá) gửi sau khi dừng gõ khoảng 400 ms và khớp đúng toàn bộ chuỗi (mục 3).
- **Ngăn kéo lộ trình**: bấm một ứng viên (hoặc mở thẳng URL có `candidate=<userId>`) để xem lộ trình, **chỉ đọc**, không có nút Ghi danh, không có radar; ứng viên chưa có lộ trình hiện thông báo 404; Esc, nút Đóng hoặc bấm nền đều đóng.
- **Nút Xuất Excel**: gửi đúng bộ lọc đang chọn, tên file lấy từ `Content-Disposition`, thiếu thì dùng `upskilling-YYYYMMDD.xlsx`, bấm đúp chỉ gửi một yêu cầu; lỗi 400 (vượt 5000) hiện thông báo tiếng Việt của máy chủ.
- Các trạng thái: đang tải, rỗng khi không khớp, lỗi 500 kèm nút "Thử lại"; ứng viên chưa có mục tiêu, họ tên dài hoặc chứa HTML hiển thị an toàn.

Ảnh trong [screenshots/DT-04/](screenshots/DT-04/): 24 ảnh, **tất cả chụp bằng API giả (nhãn "API fixture" là một dải nằm trong luồng ở đầu trang, không còn `position:fixed` đè chữ) từ `web/e2e/dt04-upskilling.visual.spec.ts`; KHÔNG có ảnh nào chụp từ stack thật và không phải dữ liệu thật từ backend**. Đặt tên `<viewport>-<trạng thái>.png`, viewport `desktop` (1440 px), `tablet` (834 px), `mobile` (390 px); trạng thái:

| Trạng thái | Ảnh |
| --- | --- |
| `01-tong-quan` | `desktop-01-tong-quan.png`, `tablet-01-tong-quan.png`, `mobile-01-tong-quan.png` |
| `02-loc-theo-lop` | `desktop-02-loc-theo-lop.png`, `tablet-02-loc-theo-lop.png`, `mobile-02-loc-theo-lop.png` |
| `03-ngan-keo-lo-trinh` | `desktop-03-ngan-keo-lo-trinh.png`, `tablet-03-ngan-keo-lo-trinh.png`, `mobile-03-ngan-keo-lo-trinh.png` |
| `04-rong` | `desktop-04-rong.png`, `tablet-04-rong.png`, `mobile-04-rong.png` |
| `05-loi` | `desktop-05-loi.png`, `tablet-05-loi.png`, `mobile-05-loi.png` |
| `06-xuat-excel` | `desktop-06-xuat-excel.png`, `tablet-06-xuat-excel.png`, `mobile-06-xuat-excel.png` |

Riêng desktop có thêm ảnh toàn trang `desktop-01-tong-quan-full.png`, `desktop-02-loc-theo-lop-full.png`, `desktop-03-ngan-keo-lo-trinh-full.png`, `desktop-04-rong-full.png`, `desktop-05-loi-full.png`, `desktop-06-xuat-excel-full.png`. Chưa có bằng chứng về giao diện chạy với backend thật (chưa chụp màn hình trên stack thật).

Chụp lại ảnh (trong `web/`): `DT04_CAPTURE_SCREENSHOTS=1 npx playwright test e2e/dt04-upskilling.visual.spec.ts`. Mặc định spec này bị bỏ qua (không có biến thì 3 ca skipped), đường dẫn ghi ảnh tính theo vị trí file spec. 24 ảnh hiện có được chụp lại ngày 2026-12-21 (lần sửa review 3) với tên cán bộ dài trong header; đã mở xem desktop-01, mobile-01, tablet-05: không đè chữ, header không tràn.

## 8. Cách chạy

Cần Docker (Postgres), Java 21 + Maven, Node 24. Các bước dựng stack giống mục 9 của [DT-03-learning-path.md](DT-03-learning-path.md); thêm:

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres
(cd mock && npm ci && npm start)                                      # mock LMS :9000
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,services/learning-service,api-gateway -am install -DskipTests
```

Đặt biến môi trường trong mỗi terminal chạy Java (PowerShell: `$env:INTERNAL_SERVICE_KEY="dev-internal-key"`):

```bash
export INTERNAL_SERVICE_KEY=dev-internal-key          # company, profile VÀ learning (cùng giá trị)
export LMS_SERVICE_KEY=dev-key                         # learning; LMS_BASE_URL mặc định http://localhost:9000
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"        # :8081
PROFILE_DEMO_DATA_ENABLED=true mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8082
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"         # :8085
mvn -f server/services/learning-service/pom.xml spring-boot:run                                         # :8084 (Flyway chạy V1 đến V6)
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/staff/upskilling
```

Sau khi learning-service đã chạy migration, nạp dữ liệu mẫu (mục 5), rồi chạy [DT-04.http](DT-04.http) từ trên xuống (token STAFF lấy bằng request 1a và 1b liền nhau vì vé SSO chỉ dùng một lần trong 60 giây). Tài khoản mẫu: `staff1@rikkeijobs.test` ứng với `lms-st-001` (STAFF), `hr1@rikkeijobs.test` / `Test@123` (HR), `candidate2@rikkeijobs.test` ứng với `lms-sv-002` (CANDIDATE).

Lưu ý:

- **`INTERNAL_SERVICE_KEY` phải giống nhau ở company, profile và learning.** Cả ba đều có mặc định `dev-internal-key` (`application.yml` của từng service), nên không đặt gì vẫn chạy; chỉ khi các service nhận giá trị khác nhau thì đồng bộ cohort và lấy tên kỹ năng mới thất bại (summary 503).
- Lần chạy thật ngày 2026-12-20 dùng DB sạch `rikkei_dt04_run` (đặt `POSTGRES_DB` cho mọi service) vì DB cục bộ `rikkei_jobs` cũ có lịch sử Flyway lệch (profile V24 sai checksum, company V11.1 chèn ngược thứ tự) nên profile-service và company-service không khởi động được trên đó; đây là trạng thái DB cục bộ.
- Dọn dữ liệu seed: chạy lại `seed.sql` sẽ xoá rồi chèn lại đúng các dòng `d4000000-*`.
- Trên PowerShell đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy. Không dùng `-am spring-boot:run`.
- Test backend: `mvn -f server/pom.xml clean test`. Frontend (trong `web/`): `npm run type-check`, `npm run lint`, `npm run build`, `npx playwright test e2e/dt04-upskilling.spec.ts`.
- Chụp lại ảnh mục 7 (trong `web/`): `DT04_CAPTURE_SCREENSHOTS=1 npx playwright test e2e/dt04-upskilling.visual.spec.ts` (PowerShell: `$env:DT04_CAPTURE_SCREENSHOTS="1"` trước). Không đặt biến này thì spec chụp ảnh bị bỏ qua, nên `npx playwright test` thường không ghi đè ảnh đã lưu.
- Bù cohort khi khởi động: learning-service tự chạy bù ở nền ngay sau khi khởi động, có thử lại giãn cách (xem mục 10). Muốn tắt: `LEARNING_COHORT_BACKFILL_ON_STARTUP=false`. Chỉ bật khi cả `LEARNING_REFRESH_ENABLED=true` và `LEARNING_COHORT_BACKFILL_ON_STARTUP=true` (cả hai mặc định `true`). Thứ tự triển khai khuyến nghị: profile-service bản mới (có `GET /internal/profiles/{userId}/cohort`) lên trước hoặc cùng lúc với learning-service.

## 9. Ca kiểm thử và tiêu chí nghiệm thu

Test backend ở `server/services/learning-service/src/test/java/com/rikkei/jobs/learning` (H2, không cần Postgres), test gateway ở `server/api-gateway`, e2e ở `web/e2e` (API giả).

| # | Tiêu chí (từ yêu cầu DT-04) | Bằng chứng |
| --- | --- | --- |
| 1 | Lọc theo lớp ra đúng ứng viên của lớp | DT-04.http 2.2 (`total` 4, lớp khác 3 và 3); `UpskillingApiTest#filterByClassCodeReturnsOnlyThatClass`; e2e "lọc theo lớp gửi classCode, ghi vào URL và xoá bộ lọc trả lại đủ" |
| 2 | Lọc theo khoá, trạng thái, kỹ năng thiếu | DT-04.http 2.3 đến 2.6; `UpskillingApiTest#filterByCourseName`, `#filterByStatusKeepsAllEnrollmentsOfMatchedUser`, `#filterBySkillIdMatchesOnlyMissingAtCurrentTarget`; `UpskillingQueryRepositoryTest` |
| 3 | Top kỹ năng thiếu và thẻ số khớp dữ liệu seed | DT-04.http 3.1 (6, 4, top 5 khớp seed); `UpskillingApiTest#summaryCountsMatchSeed`, `#summaryTop5MatchesSeedAndTieBreaksByName` |
| 4 | Excel khớp bảng đang lọc | DT-04.http 4.1, 4.2; `UpskillingExportApiTest#workbookMatchesListApiForSameFilters`, `#filterByClassCodeExportsOnlyThatClass`, `#exactly5000Allowed`, `#rejectsOver5000With400`; `UpskillingExcelExporterTest`; e2e "xuất Excel gửi đúng bộ lọc, tên file từ máy chủ, bấm đúp chỉ một yêu cầu" |
| 5 | HR và CANDIDATE gọi API nhận 403 | DT-04.http 6.1 đến 6.8 (403, chạy thật cả bốn endpoint cho HR và CANDIDATE); 6.9 (401, chạy thật một endpoint là danh sách; ba endpoint còn lại chỉ có test 401); `hrForbidden403`, `candidateForbidden403`, `adminForbidden403`, `noTokenUnauthorized401` trong `UpskillingApiTest`, `UpskillingExportApiTest`, `StaffLearningPathApiTest`; e2e "HR/CANDIDATE mở /staff/upskilling bị chặn" |
| 6 | Xem lộ trình của một ứng viên, chỉ đọc | DT-04.http 5.1 đến 5.3; `StaffLearningPathApiTest#staffGetsActivePathWithStepsAndProgress`, `#returns404WhenNoPath`, `#isReadOnly`, `#doesNotCallExternalClients`; e2e "ngăn kéo chỉ đọc: không Ghi danh, không gọi /me, Esc/Đóng/bấm nền đều đóng" |
| 7 | Ứng viên chưa có mục tiêu vẫn được liệt kê | DT-04.http 2.1 (người 10); `UpskillingApiTest#candidateWithoutTargetStillListed`; `UpskillingExportApiTest#candidateWithoutTargetExported` |
| 8 | Gateway chuyển đúng đường dẫn | `LearningRouteIntegrationTest#routesStaffUpskillingAndSubpaths` (gateway); DT-04.http 4.1 (header qua gateway) |
| 9 | Đồng bộ cohort | `CohortSyncServiceTest`, `CohortSyncIntegrationTest`, `HttpProfileCohortClientTest`, `CandidateCohortRepositoryTest`, `CandidateCohortSchemaTest`, `RefreshJobTest` |
| 10 | PR vào `test` kèm cách chạy, dữ liệu mẫu, OpenAPI, ảnh màn hình | Mục 8, mục 5, [dt04-openapi.yaml](dt04-openapi.yaml), mục 7 (**ảnh là API giả, không phải ảnh từ stack thật**) |

Frontend: các kịch bản trong `web/e2e/dt04-upskilling.spec.ts` (API giả) gồm thẻ số, biểu đồ, bảng 20 dòng và phân trang; lọc lớp ghi vào URL; đổi bộ lọc ở trang 2 thì `page=1`; lọc trạng thái và kỹ năng; trạng thái rỗng; lỗi 500 và "Thử lại"; ứng viên không mục tiêu, tên dài, tên chứa HTML; ngăn kéo chỉ đọc và mở thẳng URL; xuất Excel (đúng bộ lọc, 400 vượt 5000, thiếu `Content-Disposition` vẫn tải với tên dự phòng); menu STAFF; chặn HR và CANDIDATE. `dt04-upskilling.visual.spec.ts` chụp ảnh ở mục 7.

## 10. Rủi ro đã biết / việc để sau

- **Bù cohort cho ứng viên đã ghi danh từ trước (đã xử lý bằng bù khi khởi động).** Bảng `candidate_cohorts` bắt đầu rỗng. Từ nay `CohortStartupBackfill` (learning-service) chạy bù **bất đồng bộ (luồng nền `cohort-startup-backfill`, daemon), ngay sau khi ứng dụng sẵn sàng** (`ApplicationReadyEvent`); lỗi chỉ ghi log, không làm hỏng việc khởi động. **Có thử lại giãn cách**: 1 lần đầu, nếu còn người bù lỗi (ví dụ profile-service chưa sẵn sàng) thì thử lại tối đa 5 lần, chờ 30 giây rồi gấp đôi mỗi lần (30, 60, 120, 240, 480 giây); "chưa có hồ sơ" (404) không tính là lỗi. Cờ: `app.learning.cohort-backfill-retry-max` (biến `LEARNING_COHORT_BACKFILL_RETRY_MAX`, mặc định 5) và `app.learning.cohort-backfill-retry-delay-seconds` (biến `LEARNING_COHORT_BACKFILL_RETRY_DELAY_SECONDS`, mặc định 30). Tắt an toàn khi dừng ứng dụng (`shutdownNow`, dừng khi luồng bị ngắt). Điều kiện bật: `app.learning.refresh-enabled=true` (biến `LEARNING_REFRESH_ENABLED`, mặc định `true`) **và** `app.learning.cohort-backfill-on-startup=true` (biến `LEARNING_COHORT_BACKFILL_ON_STARTUP`, mặc định `true`; giá trị rỗng hay khác `true` thì tắt, không lỗi); đặt `LEARNING_COHORT_BACKFILL_ON_STARTUP=false` để tắt. **Thứ tự triển khai khuyến nghị**: profile-service bản mới lên trước hoặc cùng lúc, để lần bù đầu không gặp lỗi. Nếu hết số lần thử mà vẫn còn người chưa bù thì job 02:00 sẽ bù tiếp. Job `EnrollmentRefreshJob` theo lịch `LEARNING_REFRESH_CRON` (mặc định `0 0 2 * * *`, 02:00 giờ `Asia/Ho_Chi_Minh`) vẫn còn và tiếp tục bù người chưa có dòng. Lưu ý: bù chạy ở nền nên ngay sau khi khởi động danh sách có thể còn thiếu cho tới khi lần bù xong (thời gian phụ thuộc số ứng viên và profile-service, chưa đo); bù chỉ ghi cohort của người chưa có dòng, profile-service trả 404 thì bỏ qua. **Vẫn chưa có endpoint hay lệnh kích hoạt tay**: `POST /me/enrollments/refresh` chỉ đồng bộ ghi danh của chính ứng viên gọi, không bù cohort. Kiểm bằng test `CohortStartupBackfillTest` (bất đồng bộ, nuốt lỗi, thử lại, bật/tắt theo cờ, đếm đúng); **chưa chạy cơ chế thử lại trên stack sống** (chỉ có test). Đề xuất để sau nếu cần: endpoint kích hoạt cho ADMIN.
- **Cohort cũ khi ứng viên đổi lớp ở LMS.** Bản sao chỉ cập nhật ở lần ghi danh tiếp theo (hoặc không bao giờ nếu dòng đã tồn tại và ứng viên không ghi danh nữa, vì job chỉ bù người **chưa có** dòng).
- **`gap_results` là ảnh chụp**, có thể cũ hơn điểm hiện tại của ứng viên; màn hình không hiện thời điểm phân tích.
- **Ứng viên chưa mở phân tích khoảng thiếu thì không có `readiness`** (hành vi đã chọn: vẫn liệt kê, để trống).
- **Danh mục kỹ năng lỗi thì summary trả 503** (và danh sách/xuất cũng 503 khi cần tên kỹ năng), không trả tên rỗng. Kiểm bằng test, chưa chạy thật trên stack.
- **Thứ tự họ tên theo collation của cơ sở dữ liệu**, nên thứ tự chữ có dấu có thể khác giữa Postgres và H2 hoặc giữa các cấu hình locale.
- **Khớp bộ lọc `courseName` và `classCode` là khớp đúng, không khớp một phần** (xem mục 3). Cần người dùng quyết định có đổi sang "chứa" hay không; hiện tại đúng với hành vi của profile-service nhưng dễ gây hiểu nhầm cho người dùng gõ chưa đủ chữ.
- **Thanh menu khung STAFF (đã sửa ở 1440 và 1366 px, còn tràn ở 1200 đến 1355 px).** Nguyên nhân tràn ở 1440 px là mục menu cấp 1 thứ chín "Đào tạo bổ sung" của nhánh này. Đã gom "Ghép thực tập" và "Đào tạo bổ sung" thành nhóm thả xuống "Thực tập & đào tạo" (`web/src/config/menu.ts`). Sau review lần 3, CSS `web/src/app/components/layout/hr-shell.css` đổi: ngưỡng thu khoảng cách nâng từ `max-width: 1439px` lên `1535px`, thêm khối `max-width: 1439px` đặt khoảng cách menu 14 px và tên người dùng cắt ba chấm tối đa 100 px (`.hr-account-name`); dùng chung cho HR, Mentor và STAFF. Đo `scrollWidth` với tên rất dài ("Nguyễn Thị Phương Thảo Anh Minh Khôi", bị cắt ở 150 px): 1440 px trước 1487, sau 1440; 1366 px trước 1407, sau 1366 (hai ca e2e đỏ trên CSS cũ, xanh sau khi sửa; kiểm tên bị cắt, không tràn ngang, nút tài khoản trong khung nhìn). **Còn tràn, có từ trước nhánh này và ngoài phạm vi DT-04**: ở 1200 đến 1355 px thanh menu STAFF vẫn tràn (đo trước đó 1355/1280 và 1355/1200; chưa đo lại sau lần sửa 3) vì thanh menu desktop hiện từ 1200 px nhưng cần khoảng 1355 px. Đề xuất để người dùng quyết: nâng ngưỡng thu menu STAFF về nút menu lên khoảng 1360 px.
- **Lỗi "Xoá bộ lọc" đẩy lại giá trị cũ (đã sửa, hai lần).** Trước đây bấm "Xoá bộ lọc" khi ô Lớp/Khoá đang có chữ có thể đẩy lại giá trị cũ vào URL. Lần sửa 2 dùng ref `handled`; review lần 3 chỉ ra cách đó vẫn sai khi dán lại ngay đúng giá trị cũ (bị coi là đã xử lý, URL không có `classCode`). Cơ chế hiện tại trong `web/src/app/components/upskilling/upskilling-filter-bar.tsx`: cờ `dirty` đặt trong `onChange` của ô gõ, xoá khi đồng bộ từ URL hoặc sau khi commit; chỉ commit khi người dùng thật sự gõ. Có ca e2e mới "xoá bộ lọc rồi dán lại ngay đúng giá trị cũ" (đỏ trên mã cũ, xanh sau sửa); ca này không kiểm request mạng vì kết quả lớp WEB-02 lấy từ cache TanStack Query (bằng chứng là URL và 10 dòng). Ca "xoá bộ lọc" cũ nay lấy `clearedAt` trước khi bấm; chưa chạy lại trên mã trước fa52ae14 (chỉ suy luận). Ô Khoá nhận tới 255 ký tự (khớp `course_name VARCHAR(255)`), ô Lớp vẫn 100.
- **Tên schema `learning.` gõ cứng** trong các câu SQL của `UpskillingQueryRepository`; trỏ sang schema khác (biến `LEARNING_DB_SCHEMA`) sẽ làm các truy vấn này hỏng.
- **Chưa chạy thật**: xuất vượt 5000 ứng viên, lọc `IN_PROGRESS` riêng, giao diện với backend thật (ảnh chỉ là API giả).

## 11. Trạng thái xác minh

Chỉ ghi điều đã thật sự thấy. Mục chưa có bằng chứng ghi rõ.

| Hạng mục | Kết quả | Ghi chú |
| --- | --- | --- |
| Chạy thật trên stack sống (2026-12-20) | đạt | Qua gateway 8080 + identity, profile, company, learning, mock 9000, Postgres docker, DB sạch `rikkei_dt04_run`, dữ liệu seed. Số liệu và kết quả điền vào [DT-04.http](DT-04.http): danh sách và bộ lọc, summary khớp bảng kỳ vọng seed, xuất Excel (đủ ba header qua gateway), lộ trình 200/404/400, 403 và 401 |
| Seed chạy hai lần | đạt | Lần nào cũng ra `candidate_cohorts` 10, `enrollments` 15, `candidate_targets` 9, `gap_results` 72, `learning_paths` 1, `learning_path_steps` 3 |
| Playwright `dt04-upskilling` + `dt03-learning-path` + `dn04-work-shell` | PASS | 2026-12-21 (lần sửa review 3): 44 passed, 0 failed; API giả (thêm 2 ca so với 42, theo báo cáo sửa frontend); các số cũ (43 và 40 ngày 2026-12-20, 42 trước lần sửa 3) đã bị thay. `hr-workspace`, `ui-avt-topbar-avatar`, `ui01-hr-company-logo`, `tt04-evaluation-links`, `candidate-topbar`: 35 passed, 3 skipped. Lưu ý: chạy workers mặc định ngay sau `npm run build` có thể fail giả vì dev server biên dịch chậm; dùng `--workers=4` |
| Playwright `dt04-upskilling.visual` (chụp ảnh) | đã chụp lại 24 ảnh | 2026-12-21, với `DT04_CAPTURE_SCREENSHOTS=1`; không đặt biến thì spec bị bỏ qua (chạy không biến cho 3 skipped). API giả |
| `npm run type-check`, `npm run lint` | PASS | 2026-12-21 (task sửa lỗi): `type-check` sạch; `lint` 0 lỗi, 1 cảnh báo có sẵn ở `web/commitlint.config.mjs`, không thuộc DT-04 |
| `mvn -f server/pom.xml clean test` toàn bộ | PASS | 2026-12-21, có Docker, **trước lần sửa review 3** (learning-service lúc đó 728): 3061 test, 0 lỗi, 0 fail, 1 bỏ qua (`SkillProfileReadConsistencyTest`, thiếu `HS01_TEST_DB_URL`, không thuộc DT-04). Theo module: api-gateway 65, common-core 58, ai-service 126, assessment-service 230, company-service 565, identity-service 349, internship-service 5, learning-service 728, profile-service 493, recruitment-service 442. |
| `npm run build` | PASS | 2026-12-21 (task sửa lỗi): xanh. Lần 2026-12-20 exit 0, có route `/staff/upskilling` |
| learning-service sau thêm bù cohort khi khởi động | PASS | 2026-12-21: 728 test, 0 lỗi, 0 fail |
| learning-service sau lần sửa review 3 (bù cohort có thử lại) | PASS | 2026-12-21: 733 test, 0 fail, 0 lỗi (chỉ phạm vi learning-service). **Toàn repo CHƯA chạy lại sau lần sửa này**; số 3061 ở trên là trước đó, không được cộng dồn |
| OpenAPI [dt04-openapi.yaml](dt04-openapi.yaml) | đạt | `npx @redocly/cli lint` báo hợp lệ, 0 lỗi, 2 cảnh báo cấu hình (thiếu `license`, server `localhost`) |
| Ảnh màn hình | đạt, **ảnh API giả** | `docs/api/screenshots/DT-04/` có 24 ảnh (mục 7), chụp lại 2026-12-21 (lần sửa review 3, tên cán bộ dài, nhãn API fixture là dải đầu trang); không phải dữ liệu thật từ backend |
| Xuất vượt 5000, 503 danh mục lỗi trên stack | chưa có bằng chứng chạy thật | Chỉ có test tích hợp (mục 6) |

## 12. Checklist nộp PR

- [ ] Nhánh `feature/DT-04-upskilling-tracking`, PR **vào `test`** (không vào `main`), tiêu đề bắt đầu `[DT-04]`; mô tả PR nêu rõ có sửa gateway (route `/api/v1/staff/upskilling`), thêm endpoint nội bộ ở profile-service (`GET /internal/profiles/{userId}/cohort`) và migration `V6__candidate_cohorts.sql`
- [x] Có: cách chạy (mục 8), dữ liệu mẫu (`scripts/dt04/seed.sql`), OpenAPI (`dt04-openapi.yaml`), request mẫu có kết quả chạy thật (`DT-04.http`), ảnh màn hình `docs/api/screenshots/DT-04/` (ảnh là API giả, **phải ghi rõ trong mô tả PR khi mở PR**; mô tả PR chưa nằm trong repo)
- [x] Không chạm `docs/mock-contract.md`, `docs/conventions.md`; không đưa service key ra frontend
- [ ] Chạy lại `mvn -f server/pom.xml clean test` toàn repo sau lần sửa review 3 rồi điền lại mục 11 (toàn repo gần nhất: 3061 test ngày 2026-12-21, trước lần sửa này; sau đó chỉ có learning-service 733 test; `type-check`, `lint`, `build` và Playwright 44 passed đã chạy lại, CI frontend chỉ chạy `type-check`)
- [ ] Người dùng quyết định: khớp một phần hay khớp đúng cho `courseName`/`classCode`; chấp nhận hay xử lý các rủi ro ở mục 10 (thanh menu STAFF còn tràn ở 1200 đến 1355 px, có từ trước; cohort sau triển khai đã có bù khi khởi động có thử lại, người triển khai cần biết các cờ `LEARNING_COHORT_BACKFILL_*` và nên triển khai profile-service bản mới trước)
- [ ] Một bạn trong nhóm review trước, mentor duyệt PR
