# DT-02 · Gợi ý khoá học LMS cho kỹ năng thiếu, ghi danh và theo dõi tiến độ

| Mục | Giá trị |
| --- | --- |
| Mã task | DT-02 |
| Service | `learning-service` (8084) qua `api-gateway` (8080); gọi nội bộ `identity-service` (8081), `profile-service` (8082) và mock LMS (9000) |
| Frontend | `/candidate/course-suggestions`; nút "Xem khoá học gợi ý" từ `/candidate/gap-analysis`; mục menu "Khoá học gợi ý" |
| Phụ thuộc | DT-01 (phân tích khoảng thiếu, mục tiêu đã lưu), HS-01 (`skill_evidences`, tính lại điểm xác minh), mock LMS (endpoint 5, 6, 7 của [mock-contract](../mock-contract.md)) |
| OpenAPI | [dt02-openapi.yaml](dt02-openapi.yaml) (4 endpoint của learning-service), [hs01-openapi.yaml](hs01-openapi.yaml) (endpoint nội bộ `POST /internal/profiles/{userId}/lms-course-evidence`) |
| Request mẫu | [DT-02.http](DT-02.http) |
| Thiết kế | [spec DT-02](../superpowers/specs/2026-12-11-dt-02-course-suggestions-design.md) |

## 1. Mục tiêu

Trả lời "học gì để bù khoảng thiếu": với mỗi kỹ năng còn thiếu theo mục tiêu đã lưu của DT-01, gợi ý khoá LMS đúng bậc hiện tại của ứng viên, cho ghi danh, theo dõi tiến độ. Khi khoá `COMPLETED` có điểm hợp lệ thì sinh **đúng một** bằng chứng `LMS` đã xác minh cho kỹ năng đã ghi danh, điểm xác minh được tính lại và mức thiếu giảm.

Cam kết chính:

- Ghi danh không bao giờ lệch với LMS: mock lỗi thì không lưu gì (503).
- Bằng chứng không nhân đôi (`sourceRef` ổn định) và không mất khi profile-service lỗi giữa chừng (ghi bù ở lần sau).

Ngoài phạm vi:

- Lộ trình học và màn hình tổng hợp: thuộc DT-03.
- Giao diện quản trị bảng ánh xạ: không có, bảng ánh xạ là dữ liệu seed.
- Gợi ý theo JD xem thử (`?jobId=`): chỉ theo mục tiêu đã lưu.
- Thông báo (email, chuông) khi khoá hoàn thành.
- Không sửa mock và không đổi `docs/mock-contract.md`, `docs/conventions.md`.

## 2. Cơ sở dữ liệu

Schema `learning`, migration `V3__course_enrollments.sql` (hai bảng) và `V4__seed_course_mappings.sql` (seed 10 ánh xạ). Chạy được trên PostgreSQL và H2.

| Bảng | Cột chính | Ghi chú |
| --- | --- | --- |
| `skill_course_mappings` | `id`, `skill_id`, `lms_course_id`, `course_name`, `lesson_hint` (NOT NULL), `level_from`, `level_to` | Khoá duy nhất `(skill_id, lms_course_id)`. `level_from`/`level_to` là mã bậc `BASIC`..`EXCELLENT`, CHECK hợp lệ và `level_from` ≤ `level_to`. `skill_id` là id danh mục của profile-service, không có khoá ngoại chéo service. `course_name` chỉ là tên dự phòng khi mock không trả lời |
| `enrollments` | `id`, `user_id`, `lms_course_id`, `skill_id`, `status` (`ENROLLED` / `IN_PROGRESS` / `COMPLETED`), `progress` (0..100), `score` (`NUMERIC(5,2)`, 0..100 hoặc NULL), `enrolled_at`, `completed_at`, **`evidence_synced_at`** | Khoá duy nhất `(user_id, lms_course_id)`, khớp mock (mock cũng trả 409 theo cặp người dùng + khoá). `score` lưu thang 100 (đã nhân 10 từ mock). `evidence_synced_at` chỉ đặt khi đã ghi bằng chứng sang profile-service; trống nghĩa là bằng chứng còn nợ (kể cả khi `COMPLETED` mà điểm chưa hợp lệ), dùng để ghi bù ở lần đồng bộ sau |

Không có khoá ngoại giữa `enrollments` và `skill_course_mappings`; cặp `(lms_course_id, skill_id)` được kiểm ở tầng service khi ghi danh.

## 3. API

Qua gateway `http://localhost:8080/api/v1`. Vai trò: `CANDIDATE`. Người gọi lấy từ JWT, client không gửi `userId` hay `lmsUserId`. Thành công trả thẳng DTO, lỗi là `{code, message}` tiếng Việt. Chi tiết ở [dt02-openapi.yaml](dt02-openapi.yaml).

| Endpoint | Thành công | Lỗi chính |
| --- | --- | --- |
| `GET /me/course-suggestions` | 200 `{target, items:[{skill, current, required, gap, level, courses:[{lmsCourseId, name, lessonHint, levelFrom, levelTo, enrollment}]}]}` | 404 `TARGET_NOT_SET`, 503 `EXTERNAL_UNAVAILABLE` |
| `POST /me/enrollments` | 201 bản ghi ghi danh. Body `{lmsCourseId, skillId}` | 400 `VALIDATION_ERROR` (thiếu trường), 400 `BAD_REQUEST` (`skillId` không phải UUID), 404 `NOT_FOUND` (cặp khoá–kỹ năng không có trong mapping, hoặc LMS không có khoá/người dùng), 409 `ALREADY_ENROLLED`, 404 (ứng viên chưa liên kết LMS), 503 `EXTERNAL_UNAVAILABLE` |
| `GET /me/enrollments` | 200 danh sách ghi danh của mình, mới nhất trước | 401, 403 |
| `POST /me/enrollments/refresh` | 200 danh sách ghi danh sau cập nhật | 503 `EXTERNAL_UNAVAILABLE` (LMS lỗi, không đổi gì) |

Mọi endpoint còn có 401 `UNAUTHORIZED`, 403 `FORBIDDEN` (sai vai trò), 403 `MUST_CHANGE_PASSWORD`.

Bản ghi ghi danh (`Enrollment`): `{id, lmsCourseId, courseName, skillId, status, progress, score, enrolledAt, completedAt, evidenceSynced}`. `score` thang 100, 2 chữ số thập phân (ví dụ `80.00`) hoặc `null`. Trong `courses[].enrollment` của gợi ý là bản tóm tắt `{status, progress, score, enrolledAt, completedAt, ...}` hoặc `null` nếu chưa ghi danh.

Quy tắc cần nhớ:

- **Mỗi cặp (kỹ năng, khoá) một dòng gợi ý.** `items` giữ thứ tự của DT-01 (`gap` giảm dần). Kỹ năng thiếu mà không có khoá khớp vẫn nằm trong `items` với `courses: []`.
- Tên khoá (`name`) lấy từ mock LMS. Khoá có trong mapping nhưng mock không có thì **bị bỏ** khỏi gợi ý (không hiện khoá không ghi danh được). Trùng `courseId` trên mock thì giữ khoá đầu; nhiều ghi danh cùng khoá thì lấy bản mới nhất.
- Không gọi LMS khi không có khoá nào khớp bậc. LMS lỗi thì 503, **không bao giờ trả danh sách rỗng giả**.
- Ứng viên chưa liên kết LMS (identity 404) thành 404, không phải 503.
- `POST /me/enrollments`: kiểm mapping, kiểm trùng ở bảng ta (409 **trước** khi gọi mock), lấy `lmsUserId` qua identity-service, gọi mock `POST /lms/enrollments`, và **chỉ sau khi** mock trả 201 mới ghi `enrollments` (`ENROLLED`, tiến độ 0). Mock 404 thành 404; lỗi mạng, timeout, 5xx thành 503 và không ghi dòng nào. Lời gọi ngoài không nằm trong transaction.
  - **Mock 409 (LMS đã có mà bảng ta chưa có — lệch dữ liệu): tự hồi phục.** Thay vì trả 409 cho người dùng (họ sẽ kẹt mãi, không bao giờ ghi danh được), lấy lại ghi danh từ `GET /lms/enrollments/{lmsUserId}`, tìm đúng khoá rồi tạo dòng local phản chiếu trạng thái/tiến độ/điểm/`enrolled_at` của LMS (đặt `completed_at` nếu đã `COMPLETED`), trả 201. Nếu một request song song vừa tạo dòng thì dùng lại dòng đó. Chỉ khi LMS **không** liệt kê khoá đó (mâu thuẫn hiếm) mới giữ 409 `ALREADY_ENROLLED`.
- `POST /me/enrollments/refresh`: gọi `GET /lms/enrollments/{lmsUserId}` một lần rồi cập nhật các ghi danh **đã có** ở bảng ta (xem quy tắc đồng bộ ở mục 4). Ghi danh có ở ta mà mock không trả (ví dụ sau `/mock/reset`) thì giữ nguyên.
- `GET /me/enrollments` **chịu được LMS lỗi**: không gọi LMS, tên khoá lấy từ `course_name` dự phòng của mapping, không trả 503.

### Liên service

| Từ | Tới | Endpoint | Bảo vệ |
| --- | --- | --- | --- |
| learning | mock LMS (9000) | `GET /lms/courses`, `POST /lms/enrollments`, `GET /lms/enrollments/{lmsUserId}` | `X-Service-Key` (`LMS_SERVICE_KEY`), địa chỉ `LMS_BASE_URL` |
| learning | identity (8081) | `GET /internal/users/{id}/lms-identity` | `X-Internal-Key` |
| learning | profile (8082) | `POST /internal/profiles/{userId}/lms-course-evidence` | `X-Internal-Key` |

Endpoint nội bộ của profile-service nhận `{sourceRef, skillId, title, score, weight, recordedAt}`, kiểm `sourceRef` bắt đầu bằng `DT02:`, `score` trong 0..100, upsert `skill_evidences(source=LMS, verified=true, external_record_id=null)` rồi tính lại điểm xác minh; trả `{sourceRef, verifiedScore}`. Chỉ đúng đường này được `permitAll` khỏi bộ lọc JWT, và bảo vệ bằng `X-Internal-Key`: **sai hoặc thiếu khoá trả 401 `UNAUTHORIZED`** (JSON `{code, message}`). Không kiểm kỹ năng `active`; `verifiedScore` có thể null. Bằng chứng `DT02:` không bị đồng bộ đêm NT-05 (`recomputeSkills`) xoá vì không có `external_record_id`. Xem [hs01-openapi.yaml](hs01-openapi.yaml).

Cấu hình của learning-service: `LMS_BASE_URL`, `LMS_SERVICE_KEY`, `INTERNAL_SERVICE_KEY`, `LEARNING_COURSE_EVIDENCE_WEIGHT` (mặc định `1.0`), `LEARNING_REFRESH_ENABLED` (mặc định `true`), `LEARNING_REFRESH_CRON` (mặc định `0 0 2 * * *`). Timeout 5 giây, không thử lại. Service key không bao giờ ra frontend.

## 4. Công thức

**Bậc hiện tại** của kỹ năng thiếu, từ `current` của DT-01 (đã làm tròn 2 chữ số), theo ngưỡng 40/70/85 (lớp thuần Java `SkillLevel.fromScore`, không làm tròn thêm trước khi phân bậc):

| Bậc | Điều kiện trên `current` |
| --- | --- |
| `BASIC` | < 40 |
| `FAIR` | 40 đến < 70 |
| `GOOD` | 70 đến < 85 |
| `EXCELLENT` | ≥ 85 |

Biên: 39,99 → `BASIC`, 40 → `FAIR`, 69,99 → `FAIR`, 70 → `GOOD`, 84,99 → `GOOD`, 85 → `EXCELLENT`. Vì `current` đã làm tròn 2 chữ số nên 69,995 thành 70,00 và vào `GOOD` (kế thừa cách làm của DT-01).

**Quy tắc khớp mapping:** một mapping khớp khi `level_from ≤ bậc hiện tại ≤ level_to` (so theo thứ tự `BASIC < FAIR < GOOD < EXCELLENT`).

**Điểm khoá:** điểm mock thang 0–10, nhân 10 sang thang 100, giữ 2 chữ số thập phân (8 → `80.00`). Điểm mock ngoài 0–10 thì không hợp lệ: không ghi bằng chứng, ghi log cảnh báo.

**Bằng chứng ghi sang profile-service:** `source = LMS`, `verified = true`, `score` = điểm khoá thang 100, `weight = 1.0` (hằng cấu hình `app.learning.course-evidence-weight`, đối chiếu với trọng số ánh xạ LMS ở V2 của profile-service), `sourceRef = "DT02:" + enrollmentId`, `title = "Khoá LMS: " + course_name` (lấy từ mapping), `recordedAt = completed_at`. Cùng `sourceRef` gọi lại thì cập nhật, không tạo mới. Điểm kỹ năng sau đó do profile-service tính lại như mọi bằng chứng khác (trung bình có trọng số), DT-02 không có công thức riêng. Bằng chứng chỉ áp cho `enrollment.skillId` (kỹ năng ứng viên đã chọn khi ghi danh).

**Quy tắc đồng bộ (M6)**, dùng chung cho `POST /me/enrollments/refresh` và job hằng ngày:

- Trạng thái và tiến độ lấy từ mock. Dòng đã `COMPLETED` **không bị hạ** trạng thái hay tiến độ ở các lần đồng bộ sau.
- `completed_at` đặt bằng thời điểm refresh/job **lần đầu thấy** `COMPLETED` (mock không có trường này).
- Chỉ ghi bằng chứng khi điểm LMS của **lần đồng bộ đó** hợp lệ (0–10). Điểm cũ còn trên dòng không đủ. `COMPLETED` mà điểm null hoặc ngoài khoảng: giữ `COMPLETED`, **không** ghi bằng chứng, **để trống `evidence_synced_at`** để lần sau thử lại. Cố ý **không** khoá dòng lại (không đặt `evidence_synced_at`) vì điểm có thể chỉ tạm thiếu khi LMS chấm chậm — nếu khoá lại thì bằng chứng sẽ mất vĩnh viễn. Dòng vẫn ở tập "còn mở" nên refresh thủ công hoặc job đêm thử lại; mỗi lần sync chỉ gọi LMS một lần theo mẻ nên không gọi dồn dập.
- Khoá không còn trên LMS thì giữ nguyên.
- **Điểm chốt khi hoàn thành** (phương án (a) đã chọn, thay cho việc cho job đêm đồng bộ lại khoá đã `COMPLETED`): khoá **đã ghi bằng chứng** (`evidence_synced_at` đã đặt) **không được xét lại** — dòng rời tập "còn mở", nên cả `score` lưu ở local lẫn bằng chứng ở profile đều **đóng băng** tại thời điểm hoàn thành. Điểm LMS đổi sau đó **không** đẩy sang profile và **không** cập nhật `score` local, dù endpoint profile là upsert nên về kỹ thuật làm được (xem lưu ý "Điểm khoá có thể làm điểm kỹ năng giảm" dưới đây).
- Profile-service lỗi: vẫn lưu `COMPLETED`, **không** đặt `evidence_synced_at`, trả 200 với `evidenceSynced: false`; lần refresh hoặc job sau ghi bù đúng một lần.
- LMS lỗi khi refresh thì 503, không đổi gì.

## 5. Dữ liệu mẫu

Mock có 6 khoá. Seed V4 ánh xạ 10 dòng (id `00000000-0000-0000-0005-0000000000NN`, NN = 01..10; id kỹ năng theo danh mục profile-service `00000000-0000-0000-0001-0000000000MM`):

| NN | Kỹ năng | Id kỹ năng (MM) | Khoá LMS | Tên dự phòng | Bậc gợi ý |
| --- | --- | --- | --- | --- | --- |
| 01 | JAVA | 01 | `LMS-C-JAVA-02` | Java nâng cao | BASIC–GOOD |
| 02 | OOP | 13 | `LMS-C-JAVA-02` | Java nâng cao | BASIC–GOOD |
| 03 | SQL | 03 | `LMS-C-SQL-01` | SQL thực hành | BASIC–FAIR |
| 04 | SPRING_BOOT | 02 | `LMS-C-SPRING-01` | Spring Boot từ cơ bản | BASIC–FAIR |
| 05 | REST_API | 05 | `LMS-C-SPRING-01` | Spring Boot từ cơ bản | BASIC–FAIR |
| 06 | REACTJS | 09 | `LMS-C-REACT-01` | ReactJS cơ bản | BASIC–FAIR |
| 07 | JAVASCRIPT | 07 | `LMS-C-REACT-01` | ReactJS cơ bản | BASIC–FAIR |
| 08 | GIT | 04 | `LMS-C-GIT-01` | Git cho người mới | BASIC–FAIR |
| 09 | DOCKER | 11 | `LMS-C-DOCKER-01` | Docker căn bản | BASIC–FAIR |
| 10 | LINUX | 12 | `LMS-C-DOCKER-01` | Docker căn bản | BASIC–FAIR |

Quy ước seed: khoá "Cơ bản" phục vụ BASIC–FAIR; khoá duy nhất của JAVA/OOP là "Khá" nên mở rộng xuống BASIC. Mỗi dòng có `lesson_hint` một câu tiếng Việt. Chỉ là dữ liệu mẫu, có thể chỉnh theo thực tế đào tạo. **TESTING chưa có khoá mock nào**, nên không minh hoạ đóng gap TESTING bằng LMS được.

Ứng viên mẫu: C1 `lms-sv-001`, C2 `lms-sv-002`, C3 `lms-sv-003` (xem [DT-01-gap-analysis.md](DT-01-gap-analysis.md) mục 5). Mục tiêu dùng cho ví dụ: Java Backend Fresher `00000000-0000-0000-0004-000000000001`. Id kỹ năng dùng trong [DT-02.http](DT-02.http): OOP `…0001-000000000013`, REST_API `…0001-000000000005`, DOCKER `…0001-000000000011`.

## 6. Ví dụ nghiệm thu

Các ví dụ này là ca nghiệm thu (request tương ứng trong [DT-02.http](DT-02.http)). Số liệu lấy từ lần chạy trên stack sống, ghi trong phần "Trạng thái xác minh" (mục 11).

> **Lưu ý về ví dụ của design.** Design mô tả ví dụ với C1 × Java Backend Fresher (thiếu OOP, REST_API, TESTING, DOCKER). **Ví dụ đó không còn đúng khi chạy với profile thật**: C1 đã có bằng chứng tồn lưu từ các lần chạy trước và nightly-sync (đã đạt REST_API, OOP, DOCKER), nên nay chỉ còn gap **TESTING**, mà TESTING không có khoá. Cặp thay thế đã chạy: **C2 (`lms-sv-002`) × Java Backend Fresher** cho ví dụ 1, 2, 3 (phiên 2026-12-12), cùng **C1 / OOP** (ví dụ 3, trước khi C1 có bằng chứng) và **C1 / DOCKER** (ví dụ 5) ở lần chạy trước. Chạy `.http` bằng C1 cần xoá hết bằng chứng ở profile-service, hoặc đổi sang tài khoản C2.

### Ví dụ 1. Gợi ý đúng bảng (C2 × Java Backend Fresher)

Chưa chọn mục tiêu: `GET /me/course-suggestions` trả **404 `TARGET_NOT_SET`**; `GET /me/enrollments` trả **`[]`**. Sau khi chọn Java Backend Fresher, các kỹ năng thiếu và khoá gợi ý:

| Kỹ năng | `current` | `gap` | Khoá gợi ý |
| --- | --- | --- | --- |
| OOP | 0 | 60 | `LMS-C-JAVA-02` |
| REST_API | 0 | 60 | `LMS-C-SPRING-01` |
| SPRING_BOOT | 0 | 60 | `LMS-C-SPRING-01` |
| DOCKER | 0 | 40 | `LMS-C-DOCKER-01` |
| TESTING | 0 | 50 | `courses: []` (không có khoá) |
| JAVA | 65 | 5 | `LMS-C-JAVA-02` |

### Ví dụ 2. Ghi danh và 409 (C2)

- `POST /me/enrollments {LMS-C-SPRING-01, REST_API}` → **201** `{status: ENROLLED, progress: 0, score: null, evidenceSynced: false, courseName: "Spring Boot từ cơ bản"}` (`id` 87eb839c…, `enrolledAt` 2026-12-12T03:17:10Z).
- Ghi danh lại cùng khoá → **409 `ALREADY_ENROLLED`**.
- Sai cặp khoá–kỹ năng → **404**. Thiếu `lmsCourseId` → **400**.

### Ví dụ 3. Chỉ số tăng sau khi hoàn thành (C2, khoá phủ hai kỹ năng)

| Bước | Kết quả |
| --- | --- |
| Trước (`GET /me/gap-analysis`) | `readiness` **25**; REST_API `current` 0,00 `gap` 60,00; SPRING_BOOT 0,00 / 60,00 |
| `PATCH /mock/enrollments {lms-sv-002, LMS-C-SPRING-01, COMPLETED, 100, score 8}` rồi `POST /me/enrollments/refresh` | `COMPLETED`, `progress` 100, `score` **80.00**, `evidenceSynced` **true**, `completedAt` 2026-12-12T03:17:24Z |
| Sau | `readiness` **38**; REST_API rời khỏi danh sách gap (gap 60 → 0); SPRING_BOOT **vẫn** 0,00 / 60,00 |
| Refresh lần hai | giữ `COMPLETED` / 80.00 / `evidenceSynced` true, không sinh bằng chứng mới, `readiness` vẫn 38 (idempotent, `sourceRef` ổn định) |

Kết luận: **`readiness` 25 → 38, gap REST_API 60 → 0.** `LMS-C-SPRING-01` phủ cả REST_API và SPRING_BOOT, nhưng bằng chứng chỉ tính cho `enrollment.skillId` (REST_API), nên SPRING_BOOT không đổi. Vì khoá duy nhất là `(user_id, lms_course_id)`, cùng một khoá chỉ ghi danh được một lần.

Lần chạy trước (C1 / OOP, `LMS-C-JAVA-02`, mock `score 8`): `readiness` **63 → 75**, OOP gap **60 → 0**, `score` 80.00, `evidenceSynced` true, refresh lần hai không đổi.

### Ví dụ 4. LMS tắt → 503

Tắt mock (hoặc trỏ `LMS_BASE_URL` sai): `POST /me/enrollments` trả **503 `EXTERNAL_UNAVAILABLE`** và bảng `enrollments` không có dòng mới; `POST /me/enrollments/refresh` trả 503 và không đổi gì; `GET /me/course-suggestions` trả 503 (không trả danh sách rỗng giả); `GET /me/enrollments` vẫn 200 với tên dự phòng. Đã chạy ở lần trước và có e2e API giả phủ (503 ghi danh và refresh); phiên 2026-12-12 không chạy lại live.

### Ví dụ 5. Profile-service lỗi giữa chừng → ghi bù

Lần chạy trước (C1 / DOCKER, `LMS-C-DOCKER-01`, mock `score 7`): dừng profile-service rồi refresh → **HTTP 200**, DOCKER `COMPLETED`, `score` **70.00**, `evidenceSynced` **false** (DB giữ `COMPLETED`, chưa đặt `evidence_synced_at`). Bật lại profile-service rồi refresh → `evidenceSynced` **true** (ghi bù đúng một lần, cùng `sourceRef`). Sau cùng `readiness` **88**, chỉ còn TESTING trong danh sách gap. Phiên 2026-12-12 không chạy lại live; e2e API giả phủ trường hợp `evidenceSynced: false`.

## 7. Lưu ý

- **409 hai nơi.** `ALREADY_ENROLLED` do bảng của ta (trả trước khi gọi mock). Còn 409 từ mock (LMS đã có mà ta chưa có) được tự hồi phục thành 201 (xem mục 3); chỉ giữ 409 khi LMS cũng không liệt kê khoá đó.
- **503 không lưu gì.** Mock lỗi khi ghi danh thì không có dòng nào được ghi; khi refresh thì không đổi gì.
- **Profile lỗi thì ghi bù.** Trạng thái `COMPLETED` vẫn được lưu, `evidenceSynced: false`, lần refresh hoặc job sau ghi bù. Giao diện báo "Chưa cập nhật chỉ số, thử lại sau".
- **`completed_at`** đặt lần đầu thấy `COMPLETED` (thời điểm refresh hoặc job), không phải thời điểm hoàn thành thật ở LMS.
- **Job hằng ngày.** `@Scheduled` theo `app.learning.refresh-cron` (mặc định 02:00 mỗi ngày), quét mọi người dùng còn ghi danh mở, lỗi của một người chỉ ghi log và đi tiếp. Tắt bằng cờ `app.learning.refresh-enabled=false` (`LEARNING_REFRESH_ENABLED`): mặc định `false` trong Java, `true` trong `application.yml`, `false` ở profile `h2` và trong test. Job không có JWT nên ghi bằng chứng bằng khoá nội bộ. Giả định **một bản chạy** của learning-service; chạy nhiều bản cần khoá phân tán (chưa làm).
- **Điểm khoá có thể làm điểm kỹ năng giảm** (phương án (a) đã chọn): bằng chứng ghi đúng điểm khoá, điểm kỹ năng là trung bình có trọng số nên khoá điểm thấp hơn điểm hiện có sẽ kéo điểm xuống. Không đặt ngưỡng tối thiểu. Ví dụ nghiệm thu dùng điểm khoá đủ cao nên chỉ số tăng.
- **Một khoá phủ hai kỹ năng** (`LMS-C-JAVA-02`, `LMS-C-SPRING-01`, `LMS-C-REACT-01`, `LMS-C-DOCKER-01`): ghi danh một lần và bằng chứng chỉ áp cho kỹ năng đã chọn; kỹ năng còn lại vẫn thiếu (xem ví dụ 3).
- **Điểm mock thang 0–10**, client giữ thô, nhân 10 khi đồng bộ. Điểm ngoài 0–10 không ghi bằng chứng.
- **Ghi danh LMS có nhưng DB ta chưa có** (lệch dữ liệu, cửa sổ hẹp): lần ghi danh sau tự hồi phục khi mock trả 409 (xem mục 3). Riêng `refresh` thì vẫn chỉ cập nhật ghi danh **đã có** ở bảng ta, không tự tạo dòng từ LMS.
- **Bằng chứng sau nightly-sync.** `NightlySyncJob` (NT-05) có thể thêm bằng chứng IOC làm đổi điểm live, nên chỉ số trước/sau của ứng viên mẫu phụ thuộc dữ liệu đã tích luỹ (xem lưu ý ở ví dụ 1).
- Hệ quả của việc xoá dữ liệu: xoá `learning.enrollments` và `learning.candidate_targets` **không** xoá bằng chứng ở profile-service, nên điểm kỹ năng vẫn còn.

## 8. Giao diện

Trang `/candidate/course-suggestions` (tiêu đề "Khoá học gợi ý"), nối từ `/candidate/gap-analysis` bằng nút **"Xem khoá học gợi ý"** và có mục menu "Khoá học gợi ý". Trang nhóm theo kỹ năng thiếu (tên, bậc hiện tại, mức thiếu); mỗi khoá có tên, bài học gợi ý, cấp độ (`levelFrom`–`levelTo` bằng tên tiếng Việt) và nút **Ghi danh**.

- Trạng thái mỗi khoá: "Đã ghi danh", "Đang học x%", "Hoàn thành (điểm)". Nút **Cập nhật tiến độ** gọi `refresh` rồi tải lại.
- Nút Ghi danh bị khoá trong lúc gọi và sau khi thành công (bấm đúp chỉ gửi một request); 409 hiện thông báo đã ghi danh; 503 hiện thông báo LMS tạm thời không phản hồi, nút bấm lại được, giao diện không đổi.
- Khối **"Khoá đã ghi danh"** (từ `GET /me/enrollments`) liệt kê cả khoá không còn trong gợi ý khi bậc đã tăng.
- Ghi danh có `evidenceSynced: false` hiện cảnh báo "Chưa cập nhật chỉ số, thử lại sau".
- Các trạng thái khác: chưa chọn mục tiêu (lời nhắc và liên kết "Chọn mục tiêu"), gợi ý 503 (cảnh báo và nút Thử lại, **không** báo "đã đạt"), danh sách rỗng ("Bạn đã đạt mọi kỹ năng yêu cầu"), kỹ năng không có khoá ("Chưa có khoá gợi ý").

Ảnh nghiệm thu ở [docs/design/course-suggestions/](../design/course-suggestions/) (24 ảnh: desktop, tablet, mobile × bốn trạng thái gợi ý / đang học / hoàn thành / lỗi 503, mỗi trạng thái có ảnh viewport và toàn trang; ví dụ [desktop-01-suggestions.png](../design/course-suggestions/desktop-01-suggestions.png), [desktop-03-completed.png](../design/course-suggestions/desktop-03-completed.png), [desktop-04-error-503.png](../design/course-suggestions/desktop-04-error-503.png)). Ảnh chụp bằng **API giả** của e2e T7 (`web/e2e/dt02-course-suggestions.visual.spec.ts`), **không phải dữ liệu thật** từ backend.

## 9. Cách chạy

Cần Docker (Postgres, MailHog), Java 21 + Maven, Node 24. Mỗi lệnh chạy từ gốc repo, mỗi tiến trình dài một terminal. Các lệnh dưới đây là các lệnh ở đầu [DT-02.http](DT-02.http).

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,services/learning-service,api-gateway -am install -DskipTests
```

Đặt biến môi trường **trong mỗi terminal chạy Java** (PowerShell: `$env:INTERNAL_SERVICE_KEY="dev-internal-key"`):

```bash
export INTERNAL_SERVICE_KEY=dev-internal-key          # company, profile VÀ learning (cùng giá trị)
export LMS_SERVICE_KEY=dev-key                         # learning; LMS_BASE_URL mặc định http://localhost:9000
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"        # :8081 (chạy trước)
PROFILE_DEMO_DATA_ENABLED=true mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8082
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"         # :8085
mvn -f server/services/learning-service/pom.xml spring-boot:run                                         # :8084
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/candidate/course-suggestions
```

Lưu ý:

- **`INTERNAL_SERVICE_KEY=dev-internal-key` phải đặt cho cả company, profile và learning.** Khoá rỗng từ chối mọi lời gọi nội bộ, API trả 503 `EXTERNAL_UNAVAILABLE` (learning cũng dùng khoá này để ghi bằng chứng sang profile-service).
- Chạy lại `DT-02.http` từ đầu: `delete from learning.enrollments; delete from learning.candidate_targets;` rồi `POST http://localhost:9000/mock/reset` (header `X-Service-Key: dev-key`, request 0). Bằng chứng ở profile-service không bị xoá (xem mục 7).
- Đổi tiến độ giả lập ở mock: `PATCH http://localhost:9000/mock/enrollments` với `{lmsUserId, courseId, status, progress, score}` (`score` thang 0–10).
- Ví dụ 4: tắt mock (hoặc đặt `LMS_BASE_URL` sai) rồi chạy mục 6 của `DT-02.http`; bật lại mock trước mục 7. Ví dụ 5: dừng profile-service (cổng 8082) trước request 7.3, bật lại trước 7.4.
- Trên PowerShell đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy. Không dùng `-am spring-boot:run`.
- Test backend: `mvn -f server/pom.xml clean test`.
- Frontend (trong `web/`): `npm run type-check`, `npm run lint`, `npm run build`, `npx playwright test e2e/dt02-course-suggestions.spec.ts`.

## 10. Ca kiểm thử và tiêu chí nghiệm thu

Backend (`server/services/learning-service/src/test/java/com/rikkei/jobs/learning`): `CourseSchemaTest`, `CourseMappingSeedTest`, `CourseEntityMappingTest`, `SkillLevelTest`, `CourseScoreTest`, `CourseSuggestionApiTest`, `CourseSuggestionServiceTest`, `CourseSuggestionMapperTest`, `EnrollmentApiTest`, `EnrollmentServiceTest`, `EnrollRequestTest`, `EnrollmentMapperTest`, `EnrollmentRefreshServiceTest`, `EnrollmentRefreshApiTest`, `RefreshJobTest`, `HttpLmsCourseClientTest`, `HttpLmsIdentityClientTest`, `HttpProfileEvidenceClientTest`, `AppPropertiesTest`, `LearningExceptionHandlerTest`. Test của endpoint nội bộ và gateway nằm ở profile-service và api-gateway.

| # | Ca | Tiêu chí |
| --- | --- | --- |
| 1 | Ví dụ 1: gợi ý đúng bảng | OOP → `LMS-C-JAVA-02`; REST_API, SPRING_BOOT → `LMS-C-SPRING-01`; DOCKER → `LMS-C-DOCKER-01`; TESTING → `courses: []`; chưa chọn mục tiêu → 404 `TARGET_NOT_SET` |
| 2 | Bậc và khớp mapping | Biên 39,99 / 40 / 69,99 / 70 / 84,99 / 85 đúng bậc; mapping khớp khi `level_from ≤ bậc ≤ level_to` |
| 3 | Ví dụ 2: ghi danh | 201 `ENROLLED`; lần hai 409 `ALREADY_ENROLLED`; sai cặp 404; thiếu trường 400 |
| 4 | Ví dụ 3: chỉ số tăng | Refresh → `score 80.00`, `evidenceSynced true`; gap kỹ năng đã ghi danh giảm; refresh lần hai không sinh bằng chứng mới |
| 5 | Ví dụ 4: LMS lỗi | Ghi danh 503 và không lưu dòng nào; refresh 503 không đổi gì; `GET /me/enrollments` vẫn 200 |
| 6 | Ví dụ 5: profile lỗi | Refresh 200, `evidenceSynced false`, giữ `COMPLETED`; refresh sau ghi bù đúng một lần |
| 7 | Quy tắc đồng bộ | Không hạ `COMPLETED`; chỉ ghi bằng chứng khi điểm lần đó hợp lệ; khoá đã đồng bộ không xét lại |
| 8 | Phân quyền | Vai trò khác `CANDIDATE` 403; người khác không đọc được ghi danh của mình |
| 9 | Endpoint nội bộ profile | Sai hoặc thiếu `X-Internal-Key` → 401 `UNAUTHORIZED`; ghi lặp cùng `sourceRef` vẫn một bằng chứng; điểm ngoài 0..100 → 400 |
| 10 | Seed | Đúng 10 dòng, mọi `skill_id` thuộc danh mục gốc, `level_from ≤ level_to`, mọi `lms_course_id` thuộc 6 khoá mock |

Frontend: 12 kịch bản Playwright ở `web/e2e/dt02-course-suggestions.spec.ts` (API giả, không cần backend):

1. Hiện bốn kỹ năng, khoá và bài học gợi ý, cấp độ tiếng Việt.
2. Ghi danh gửi đúng body, khoá nút, hiện "Đã ghi danh", bấm đúp chỉ một body.
3. 409 hiện thông báo đã ghi danh.
4. 503 khi ghi danh hiện thông báo LMS, nút bấm lại được.
5. Cập nhật tiến độ hiện "Hoàn thành (điểm 80)".
6. `evidenceSynced: false` hiện "Chưa cập nhật chỉ số, thử lại sau".
7. Refresh không khả dụng hiện lỗi, không đổi trạng thái.
8. Khối "Khoá đã ghi danh" liệt kê cả khoá không còn trong gợi ý.
9. Chưa chọn mục tiêu: lời nhắc và liên kết "Chọn mục tiêu".
10. 503 gợi ý: cảnh báo và "Thử lại", không báo đã đạt.
11. Danh sách rỗng: "Bạn đã đạt mọi kỹ năng yêu cầu".
12. Màn hình 390 px không tràn ngang.

## 11. Trạng thái xác minh

Chỉ ghi điều đã thật sự chạy. Nguồn: `docs/agent/progress-dt02.md`.

| Hạng mục | Kết quả | Ghi chú |
| --- | --- | --- |
| Chạy thật trên stack sống, lần trước (2026-12-11, M6 T6) | đạt | Qua gateway 8080 + identity/profile/learning + mock 9000, Postgres docker. Ví dụ 3 (C1 / OOP: `readiness` 63 → 75, gap 60 → 0, `score` 80.00, idempotent) và ví dụ 5 (C1 / DOCKER: `evidenceSynced false` khi profile tắt, ghi bù đúng một lần, `readiness` 88). Ví dụ 4 (503 LMS tắt) cũng đã chạy ở lần này, ghi nhận ở progress là "đã có số liệu ở lần chạy trước" |
| Xác nhận lại trên stack sống (2026-12-12, phiên M7) | đạt | Stack chạy sẵn (gateway 8080, identity 8081 dev, profile 8082, learning 8084, mock 9000), điều khiển trực tiếp bằng `curl`; chỉ xoá `learning.candidate_targets` và `learning.enrollments`. Ví dụ 1, 2, 3 chạy với C2: gợi ý đúng bảng, 201 / 409 / 404 / 400, `readiness` 25 → 38, gap REST_API 60 → 0, SPRING_BOOT không đổi, refresh lần hai idempotent |
| Ví dụ 4 (503) và 5 (profile tắt) trong phiên 2026-12-12 | chưa chạy lại live | Không dừng dịch vụ dùng chung; `java` trên PATH là 17 nên không dựng lại profile-service an toàn. Phủ bằng số liệu lần trước và e2e API giả T7 (503 ghi danh và refresh, `evidenceSynced: false`) |
| `mvn clean test` learning-service | đạt (tại M6) | 373 test, 0 lỗi (2026-12-11, chạy toàn bộ). Gateway 51 test, 0 lỗi (tại M5). Chưa chạy lại sau M7 theo ghi nhận của progress |
| `npm run type-check` / `lint` / `build`, Playwright `dt02-course-suggestions.spec.ts` | chưa ghi kết quả | Progress không ghi kết quả chạy các lệnh này; chạy lại trước khi nộp PR (CI chỉ chạy `type-check`, không chặn) |
| Ảnh màn hình | đạt, **ảnh API giả** | `docs/design/course-suggestions/` có 24 ảnh do e2e T7 chụp bằng API giả, không phải dữ liệu thật từ backend |
| Điểm live sau nightly-sync | lưu ý | C1 nay chỉ còn gap TESTING do bằng chứng tồn lưu và nightly-sync; số ví dụ 1–3 lấy từ C2, ví dụ 3 (63 → 75) và 5 từ C1 ở lần chạy trước |

## 12. Checklist nộp PR

- [ ] Nhánh `feature/DT-02-course-suggestions`, PR **vào `test`** (không vào `main`), tiêu đề `[DT-02] Gợi ý khoá học LMS cho kỹ năng thiếu, ghi danh và theo dõi tiến độ`; mô tả PR nêu rõ có sửa thêm profile-service (endpoint nội bộ) và gateway (route)
- [ ] Có: cách chạy, dữ liệu mẫu, OpenAPI (`dt02-openapi.yaml`, cập nhật `hs01-openapi.yaml`), request mẫu `DT-02.http`, migration `V3__course_enrollments.sql` và `V4__seed_course_mappings.sql`
- [ ] Năm ví dụ nghiệm thu khớp kết quả API (test); ghi danh 503 không lưu gì; khoá đã `COMPLETED` không bị hạ; bằng chứng đúng một lần, ghi bù khi profile lỗi
- [ ] Không chạm `docs/mock-contract.md`, `docs/conventions.md`; không đưa service key ra frontend
- [ ] Tự chạy `npm run type-check`, `npm run lint` và `npm run build` ở `web/` (CI chỉ chạy `type-check`) và điền lại mục 11
- [ ] Một bạn trong nhóm review trước, mentor duyệt PR
