# DT-03 · Lộ trình học bổ sung theo khoảng thiếu

| Mục | Giá trị |
| --- | --- |
| Mã task | DT-03 |
| Service | `learning-service` (8084) qua `api-gateway` (8080); gọi nội bộ `profile-service` (8082) thông qua DT-01 và mock LMS (9000) thông qua DT-02 |
| Frontend | `/candidate/learning-path` ("Lộ trình của tôi"); nút dẫn từ `/candidate/course-suggestions`; mục menu "Lộ trình của tôi" (trước đây trỏ `/candidate/roadmap`) |
| Phụ thuộc | DT-01 (phân tích khoảng thiếu, mục tiêu đã lưu), DT-02 (gợi ý khoá, ghi danh, đồng bộ tiến độ), mock LMS (endpoint 5, 6, 7 của [mock-contract](../mock-contract.md)) |
| OpenAPI | [dt03-openapi.yaml](dt03-openapi.yaml) (3 endpoint của learning-service) |
| Request mẫu | [DT-03.http](DT-03.http) |
| Thiết kế | [spec DT-03](../superpowers/specs/2026-12-18-dt-03-learning-path-design.md) |

## 1. Mục tiêu

Ứng viên đã biết mình thiếu gì (DT-01) và học khoá nào (DT-02), nhưng chưa có một danh sách có thứ tự để đi theo và thấy mình tiến bao xa. DT-03 sinh **lộ trình** từ hai kết quả đó, theo dõi tiến độ tới vị trí mục tiêu và giữ lịch sử khi ứng viên đổi mục tiêu.

Theo đề cho, DT-03 gồm:

- **Hai bảng** `learning_paths` và `learning_path_steps` (migration `V5`).
- **Hai endpoint theo đề**: `POST /me/learning-path` (tạo) và `GET /me/learning-path` (đọc). Thêm một endpoint ngoài đề: `GET /me/learning-path/history` (xem mục 7).
- **Bước sang `DONE` khi ghi danh tương ứng `COMPLETED`**; phần trăm hoàn thành tăng theo.
- **Đổi mục tiêu thì lộ trình cũ được lưu trữ** (`ARCHIVED`), xem lại được, không mất dữ liệu.
- Màn "Lộ trình của tôi": vòng tròn mức sẵn sàng, radar hai lớp (hiện tại / yêu cầu), dòng thời gian bước, banner khi hoàn thành.

Cam kết chính (anti-goal): không báo sai tiến độ. Không có bước `DONE` khi khoá chưa hoàn thành; không có bước kẹt `TODO` dù khoá đã xong; không có hai lộ trình `ACTIVE` cùng lúc; lộ trình của mục tiêu cũ không hiện như đang chạy.

Ngoài phạm vi:

- Gợi ý khoá mới ngoài bảng ánh xạ DT-02; không sửa bảng ánh xạ hay seed khoá (TESTING vẫn chưa có khoá).
- Thông báo email hoặc chuông ("thông báo" chỉ là banner trên màn hình).
- Tự sinh lộ trình mới khi đổi mục tiêu: đổi mục tiêu chỉ lưu trữ lộ trình cũ, ứng viên bấm tạo (xem mục 7).
- Không sửa mock và không đổi `docs/mock-contract.md`, `docs/conventions.md`.

## 2. Cơ sở dữ liệu

Schema `learning`, migration `V5__learning_paths.sql` (hai bảng), chạy được trên PostgreSQL và H2.

| Bảng | Cột chính | Ghi chú |
| --- | --- | --- |
| `learning_paths` | `id`, `user_id`, `target_type` (`POSITION` / `JOB`), `target_id`, `readiness_at_start` (0..100), `status` (`ACTIVE` / `ARCHIVED`), `created_at`, **`archived_at`** (NULL khi đang chạy), **`active_user_id`** | Một người chỉ có **một** lộ trình `ACTIVE` nhờ `active_user_id`: bằng `user_id` khi `ACTIVE`, NULL khi `ARCHIVED`, kèm UNIQUE. NULL không đụng nhau nên một người có nhiều lộ trình `ARCHIVED`. Cách này chạy được cả trên H2 (không có unique index một phần). Vi phạm khoá bắt thành 409 |
| `learning_path_steps` | `path_id` (FK `ON DELETE CASCADE`), `step_order` (từ 1), `skill_id`, `lms_course_id`, **`mandatory`**, `status` (`TODO` / `DOING` / `DONE`), `done_at` | Khoá chính `(path_id, step_order)`; UNIQUE `(path_id, lms_course_id)`; CHECK `done_at` chỉ có khi `DONE` |

`target_type`/`target_id` dùng lại `TargetType` và id của DT-01. Không có khoá ngoại sang `candidate_targets`, `skill_course_mappings` hay `enrollments`; bước được ghép với ghi danh theo `(user_id, lms_course_id)` ở tầng service, như DT-02.

## 3. API

Qua gateway `http://localhost:8080/api/v1` (đã thêm `/api/v1/me/learning-path` và `/api/v1/me/learning-path/**` vào route `learning`). Vai trò: `CANDIDATE`. Người gọi lấy từ JWT, client không gửi `userId`. Thành công trả thẳng DTO, lỗi là `{code, message}` tiếng Việt. Chi tiết ở [dt03-openapi.yaml](dt03-openapi.yaml).

| Endpoint | Thành công | Lỗi chính |
| --- | --- | --- |
| `POST /me/learning-path` | 201 `LearningPath` (`radar` và `synced` là `null`) | 404 `TARGET_NOT_SET`, 409 `LEARNING_PATH_ACTIVE`, 409 `NO_LEARNING_STEPS`, 503 `EXTERNAL_UNAVAILABLE` |
| `GET /me/learning-path` | 200 `LearningPath` đầy đủ | 404 `LEARNING_PATH_NOT_FOUND` |
| `GET /me/learning-path/history` | 200 `{items:[{id, target, createdAt, archivedAt, readinessAtStart, progress}]}`, tối đa 50, mới lưu trữ nhất trước | không có lỗi riêng |

Mọi endpoint còn có 401 `UNAUTHORIZED`, 403 `FORBIDDEN` (sai vai trò) và 403 `MUST_CHANGE_PASSWORD`.

### Cấu trúc phản hồi `LearningPath`

| Trường | Nội dung |
| --- | --- |
| `id`, `status`, `createdAt` | Mã lộ trình, `ACTIVE` hoặc `ARCHIVED`, thời điểm tạo |
| `target` | `{type, id, name}` của mục tiêu (`POSITION` hoặc `JOB`) |
| `progress` | `{done, total, percent}`. `percent` = `done / total × 100`, làm tròn nửa lên thành số nguyên. Hoàn thành khi `percent == 100` |
| `readiness` | `{atStart, current}`. `atStart` chụp lúc tạo, **không đổi sau đó**. `current` tính lại từ DT-01; `null` khi profile-service lỗi |
| `radar` | Danh sách `{skill, current, required}` cho **mọi** kỹ năng của mục tiêu, kể cả kỹ năng đã đạt. `null` khi profile-service lỗi, và luôn `null` ở phản hồi của `POST` |
| `steps` | `{order, skill, mandatory, course:{lmsCourseId, name, lessonHint}, status, doneAt, enrollment}`. `enrollment` là `{skillId, status, progress, score, enrolledAt, completedAt}` hoặc `null` nếu chưa ghi danh. Tên khoá lấy từ `course_name` của mapping, không gọi LMS để dựng danh sách |
| `uncovered` | Kỹ năng còn thiếu nhưng không vào được bước nào: `{skill, reason}` với `reason` là `NO_COURSE` hoặc `SHARED_COURSE` (mục 4) |
| `synced` | `true` nếu lần đồng bộ ghi danh với LMS lúc đọc thành công, `false` nếu LMS lỗi; `null` ở phản hồi của `POST` |

### Liên service

| Từ | Tới | Việc | Bảo vệ |
| --- | --- | --- | --- |
| learning | profile (8082), qua `GapAnalysisService` của DT-01 | Lấy điểm kỹ năng để tính khoảng thiếu, `readiness`, `radar`. `POST` gọi một lần | `X-Internal-Key` |
| learning | mock LMS (9000), qua clients của DT-02 | `GET /lms/courses` (dựng gợi ý khi tạo), `GET /lms/enrollments/{lmsUserId}` (đồng bộ ghi danh khi `GET`) | `X-Service-Key` (`LMS_SERVICE_KEY`), địa chỉ `LMS_BASE_URL` |
| gateway | learning | Route `learning` có thêm `/api/v1/me/learning-path` và `/api/v1/me/learning-path/**` | JWT |

DT-03 không thêm client mới: tái dùng `GapAnalysisService` (mở rộng cộng thêm để trả cả kỹ năng đã đạt cho radar) và `CourseSuggestionService.suggestionsFor` (tách từ `suggestions`, không đổi hành vi DT-02).

## 4. Quy tắc

**Thứ tự bước (`POST`).** Sắp kỹ năng thiếu: **bắt buộc trước**, rồi `gap` giảm dần, hoà thì theo mã kỹ năng tăng dần (ổn định). `step_order` gán tuần tự từ 1. `readiness.atStart` lấy từ `readiness` của phân tích DT-01 lúc tạo.

**Chọn khoá.** Mỗi kỹ năng lấy tối đa **2** khoá khớp bậc hiện tại, khoá nhẹ bậc hơn đứng trước (`level_from` tăng dần, rồi mã khoá).

**Một khoá, một bước.** Khoá đã được kỹ năng ưu tiên cao hơn lấy rồi thì không lặp lại. Lý do: ghi danh duy nhất theo `(user, khoá)` và bằng chứng DT-02 chỉ ghi cho một kỹ năng, nên hai bước cùng khoá sẽ không bao giờ ghi danh riêng được. Kỹ năng bị bỏ lại vào `uncovered`:

- `SHARED_COURSE`: có khoá khớp bậc nhưng khoá duy nhất đã dùng cho kỹ năng ưu tiên cao hơn (ví dụ SPRING_BOOT chung `LMS-C-SPRING-01` với REST_API; JAVA chung `LMS-C-JAVA-02` với OOP).
- `NO_COURSE`: không có khoá khớp bậc, hoặc LMS không có khoá (ví dụ TESTING, chưa có khoá nào).

**Trạng thái ban đầu của bước:** theo ghi danh sẵn có: chưa ghi danh `TODO`, đang học `DOING`, đã `COMPLETED` thì `DONE` (`done_at` lấy từ `completed_at`).

**Lỗi khi tạo:**

- 404 `TARGET_NOT_SET` nếu chưa chọn mục tiêu.
- 409 `LEARNING_PATH_ACTIVE` nếu đã có lộ trình `ACTIVE` cùng mục tiêu và chưa hoàn thành. Lộ trình đã 100% bước thì `POST` lưu trữ nó rồi tạo lộ trình mới từ khoảng thiếu còn lại.
- 409 `NO_LEARNING_STEPS` nếu không có bước nào (đã đạt hết hoặc không có khoá bù).
- 503 `EXTERNAL_UNAVAILABLE` khi DT-01/LMS lỗi, không ghi gì. Mọi lời gọi HTTP xong trước khi ghi, ghi lộ trình và bước trong một transaction.

**Cập nhật trạng thái.** Ba điểm móc cộng thêm vào code DT-02/DT-01, bọc try/catch nên lỗi của DT-03 không làm hỏng luồng cũ (chỉ log WARN):

1. `EnrollmentServiceImpl.enroll`: bước khớp `(user, lms_course_id)` từ `TODO` sang `DOING`.
2. `EnrollmentRefreshServiceImpl.syncOne`: khi dòng thành `COMPLETED`, bước khớp sang `DONE`, `done_at` = `completed_at`.
3. `CandidateTargetServiceImpl.setTarget`: lộ trình `ACTIVE` lệch mục tiêu mới thì `ARCHIVED`, đặt `archived_at`. Chọn lại đúng mục tiêu hiện tại thì giữ nguyên.

**`reconcile(userId)`** (idempotent, một transaction, không gọi HTTP) chạy đầu mỗi `GET`/`POST` để tự lành khi móc lỗi:

- Lộ trình `ACTIVE` lệch `candidate_targets` thì `ARCHIVED`.
- Mỗi bước chưa `DONE`: có ghi danh `COMPLETED` thì `DONE`; có `ENROLLED`/`IN_PROGRESS` thì `DOING`; không có thì `TODO`.
- **`DONE` không bao giờ bị hạ.**

`DONE` chỉ dựa vào ghi danh `COMPLETED`, không chờ bằng chứng sang profile-service, để % tiến độ không kẹt khi profile lỗi.

**`percent`** làm tròn nửa lên: 1/3 → 33, 2/3 → 67, 1/2 → 50.

**`readiness_at_start`** cố định từ lúc tạo; cập nhật tiến độ sau đó chỉ đổi `readiness.current`.

## 5. Dữ liệu mẫu

Ca nghiệm thu: **C2 (`candidate2@rikkeijobs.test`, `lms-sv-002`) × Java Backend Fresher** (`00000000-0000-0000-0004-000000000001`). Mục tiêu đổi sang Frontend ReactJS Fresher (`00000000-0000-0000-0004-000000000002`) ở ví dụ 3. Dữ liệu ứng viên, vị trí và 20 mã kỹ năng xem [DT-01-gap-analysis.md](DT-01-gap-analysis.md) mục 5.

Khoá LMS và ánh xạ liên quan (seed V4 của DT-02, xem [DT-02-course-suggestions.md](DT-02-course-suggestions.md) mục 5):

| Kỹ năng | Id kỹ năng | Khoá LMS |
| --- | --- | --- |
| OOP | `00000000-0000-0000-0001-000000000013` | `LMS-C-JAVA-02` |
| JAVA | `…0001-000000000001` | `LMS-C-JAVA-02` (dùng chung với OOP) |
| REST_API | `00000000-0000-0000-0001-000000000005` | `LMS-C-SPRING-01` |
| SPRING_BOOT | `…0001-000000000002` | `LMS-C-SPRING-01` (dùng chung với REST_API) |
| DOCKER | `00000000-0000-0000-0001-000000000011` | `LMS-C-DOCKER-01` |
| TESTING | | không có khoá |

**Đổi tiến độ giả lập ở mock:** `PATCH http://localhost:9000/mock/enrollments` (header `X-Service-Key: dev-key`) với `{lmsUserId, courseId, status, progress, score}`, `score` thang 0–10. **Phải ghi danh trước** bằng `POST /me/enrollments {lmsCourseId, skillId}`, vì mock chỉ có bản ghi ghi danh sau bước đó; thiếu thì `PATCH` trả 404 "Lượt ghi danh không tồn tại". Sau đó `GET /me/learning-path` (tự đồng bộ) hoặc `POST /me/enrollments/refresh` để học lại trạng thái.

## 6. Ví dụ nghiệm thu

Các ví dụ khớp [DT-03.http](DT-03.http). Số liệu là **kết quả chạy thật ngày 2026-12-18** (mục 11), ứng viên C2.

### Ví dụ 1. Tạo lộ trình (C2 × Java Backend Fresher)

Bước: `GET /me/learning-path` khi chưa lập → 404 `LEARNING_PATH_NOT_FOUND`; `PUT /me/target {positionId}` → 200 Java Backend Fresher; `POST /me/learning-path` → **201**, `readiness` `atStart` 25 / `current` 25, `progress {done:0, total:3, percent:0}`.

| `order` | Kỹ năng | Bắt buộc | Khoá |
| --- | --- | --- | --- |
| 1 | OOP | có | `LMS-C-JAVA-02` |
| 2 | REST_API | có | `LMS-C-SPRING-01` |
| 3 | DOCKER | không | `LMS-C-DOCKER-01` |

`uncovered` (3): SPRING_BOOT và JAVA lý do `SHARED_COURSE` (đã có khoá ở bước khác), TESTING lý do `NO_COURSE`. `GET` ngay sau đó: 200, ba bước `TODO`, `percent` 0, `synced` true, `radar` 8 kỹ năng. Lỗi đi kèm: `POST` lần hai → 409 `LEARNING_PATH_ACTIVE`; HR gọi → 403 `FORBIDDEN`; không có token → 401 `UNAUTHORIZED`.

### Ví dụ 2. Hoàn thành một khoá rồi mở lộ trình

Bước: `POST /me/enrollments` khoá và kỹ năng của bước 1 (201; đọc lại lộ trình thì bước 1 là `DOING`) → `PATCH /mock/enrollments {lms-sv-002, LMS-C-JAVA-02, COMPLETED, 100, score 8}` → `GET /me/learning-path`.

Kết quả: bước 1 `DONE`, `progress` 1/3 = **33%**, `readiness` **25 → 38**, OOP trên radar **0 → 80**, `synced` true. (Chạy `PATCH` khi chưa ghi danh thì mock trả 404.)

### Ví dụ 3. Đổi mục tiêu

Bước: `PUT /me/target` sang Frontend ReactJS Fresher → 200; `GET /me/learning-path` → **404**; `GET /me/learning-path/history` → 1 mục `ARCHIVED` của Java Backend (có `archivedAt`, `readinessAtStart` 25, `progress` 1/3 = 33%); `POST /me/learning-path` → **201** với 1 bước (REST_API, không bắt buộc, `LMS-C-SPRING-01`), `readiness.atStart` 71, `uncovered` CLEAN_CODE (`NO_COURSE`). `PUT` lại **cùng** mục tiêu → 200, lộ trình vẫn `ACTIVE`, cùng `id` (chọn lại không lưu trữ).

### Ví dụ 4. Hoàn thành mọi bước

Lộ trình ReactJS chỉ có 1 bước nên một `PATCH` là đủ. Ghi danh + `PATCH` + `POST /me/enrollments/refresh` → `COMPLETED`, `score` 80.00, `evidenceSynced` true. `GET`: `progress {done:1, total:1, percent:100}`, `readiness` **71 → 86**, lộ trình vẫn `ACTIVE`. `POST /me/learning-path` lần nữa → **409 `NO_LEARNING_STEPS`** (kỹ năng còn lại, CLEAN_CODE, không có khoá). Banner hoàn thành và việc `POST` lưu trữ lộ trình 100% phủ bằng test; ví dụ live không còn khoảng thiếu có khoá nên không tạo được lộ trình mới.

### Ví dụ 5. Mock LMS tắt

Điều kiện: còn **ít nhất một ghi danh chưa `COMPLETED`** (chạy thật: ghi danh `LMS-C-DOCKER-01`, DOCKER). Tắt mock rồi `GET /me/learning-path` → **200 `synced: false`** (khoảng 0,09 giây, không 503); dữ liệu bước lấy từ DB, trạng thái là giá trị đã lưu ở lần đồng bộ trước. Bật lại mock → `synced: true`. Nếu **mọi ghi danh đã `COMPLETED`** thì learning-service không gọi LMS và vẫn trả `synced: true` dù mock tắt.

## 7. Lưu ý

- **100% bước chưa chắc là readiness 100.** `DONE` chỉ dựa vào ghi danh `COMPLETED`; điểm khoá thấp hoặc kỹ năng `uncovered` khiến `readiness.current` còn dưới 100. Giao diện báo hoàn thành kèm kỹ năng còn thiếu và nút "Tạo lộ trình mới" khi `readiness.current < 100`.
- **`GET` tự đồng bộ ghi danh** với LMS (tốt nhất có thể), nên có thể chậm tới 5 giây khi LMS treo. Lỗi LMS chỉ log và trả `synced: false`. Đổi lại không phải chờ job đêm.
- **Profile-service lỗi** thì `readiness.current` và `radar` là `null` (không 503 như DT-01); các bước vẫn trả đầy đủ.
- **Lịch sử không gọi HTTP.** `target.name` của mục tiêu kiểu JD có thể không có tên vì không gọi sang company-service.
- **Đổi mục tiêu chỉ lưu trữ**, không tự sinh lộ trình mới (sinh lộ trình cần gọi LMS và profile-service, không nên nằm trong luồng đổi mục tiêu). Ứng viên bấm "Tạo lộ trình".
- **`uncovered` gồm cả `SHARED_COURSE` và `NO_COURSE`.** Nếu chỉ thấy TESTING là chưa đủ: SPRING_BOOT và JAVA cũng nằm đó vì khoá của chúng đã dùng ở bước khác (ví dụ 1).
- **Quyết định ngoài đề cho (cần người review kiểm):** cột `archived_at` và endpoint `GET /me/learning-path/history` (để lịch sử đúng thứ tự); trường `uncovered`; cột `mandatory` ở bước (để `GET` không phụ thuộc profile-service); một khoá một bước; `readiness`/`radar` `null` thay vì 503.
- **Móc lỗi không làm hỏng DT-02.** Lỗi khi cập nhật bước chỉ log WARN; lần `GET`/`POST` sau `reconcile` sửa lại.

## 8. Giao diện

Trang `/candidate/learning-path` (tiêu đề "Lộ trình của tôi"), nối từ `/candidate/course-suggestions` bằng nút dẫn và có mục menu "Lộ trình của tôi" (đã đổi `href` từ `/candidate/roadmap`). Gồm: vòng tròn **Mức sẵn sàng** (`readiness.current`, kèm giá trị lúc tạo) và thanh tiến độ lộ trình; **radar** hai lớp hiện tại / yêu cầu có chú giải và bảng số; dòng thời gian các bước (bắt buộc, trạng thái, tiến độ khoá); danh sách kỹ năng chưa có khoá bù; khối "Lịch sử lộ trình".

- Nút **Ghi danh** gọi `POST /me/enrollments` của DT-02 (khoá và kỹ năng lấy từ bước); **Tiếp tục học** mở khoá bên LMS nếu cấu hình biến `NEXT_PUBLIC_LMS_COURSE_URL_TEMPLATE` (mẫu địa chỉ có `{courseId}`, để trống thì chỉ hiện tiến độ). Không đưa service key ra frontend. Sau mỗi thao tác refetch `GET` lộ trình.
- Chưa có lộ trình `ACTIVE` (chưa tạo, hoặc vừa đổi mục tiêu): lời nhắc và nút "Tạo lộ trình"; bấm đúp chỉ gửi một `POST`. Chưa chọn mục tiêu: liên kết "Chọn mục tiêu".
- `radar` là `null`: hiện thông báo thay vì vẽ rỗng. `synced: false`: hiện thông báo chưa đồng bộ nhưng không chặn trang.
- Banner "Bạn đã hoàn thành lộ trình" khi `percent == 100`; nếu `readiness.current < 100` kèm kỹ năng còn thiếu và nút "Tạo lộ trình mới"; readiness 100 thì không có nút.

Ảnh nghiệm thu ở [docs/screenshots/DT-03/](../screenshots/DT-03/) (24 ảnh: desktop, tablet, mobile × bốn trạng thái lộ trình / hoàn thành / chưa có lộ trình / radar không tải được, mỗi trạng thái có ảnh viewport và toàn trang; ví dụ [desktop-01-lo-trinh.png](../screenshots/DT-03/desktop-01-lo-trinh.png), [desktop-02-hoan-thanh.png](../screenshots/DT-03/desktop-02-hoan-thanh.png), [desktop-04-radar-khong-tai-duoc.png](../screenshots/DT-03/desktop-04-radar-khong-tai-duoc.png)). Ảnh chụp bằng **API giả** của Playwright (`web/e2e/dt03-learning-path.visual.spec.ts`), **không phải dữ liệu thật** từ backend.

## 9. Cách chạy

Cần Docker (Postgres, MailHog), Java 21 + Maven, Node 24. Mỗi lệnh chạy từ gốc repo, mỗi tiến trình dài một terminal. Các bước dựng stack giống mục 9 của [DT-02-course-suggestions.md](DT-02-course-suggestions.md); các lệnh đã dùng ở lần chạy thật:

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
mvn -f server/services/learning-service/pom.xml spring-boot:run                                         # :8084 (Flyway chạy V5)
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/candidate/learning-path
```

Lưu ý:

- **`INTERNAL_SERVICE_KEY=dev-internal-key` phải đặt cho cả company, profile và learning**, nếu không API trả 503 `EXTERNAL_UNAVAILABLE`.
- **Dùng DB sạch nếu gặp lỗi migration.** DB local cũ (`rikkei_jobs`, volume cũ) có thể lệch lịch sử Flyway với nhánh hiện tại (ví dụ checksum profile v24, hoặc company `V11.1` báo `company_branch already exists`); đó là trạng thái DB cục bộ, không phải lỗi của DT-03. Tạo DB mới (lần chạy thật dùng `rikkei_dt03`) rồi trỏ `IDENTITY_DB_URL`, `PROFILE_DB_URL`, `COMPANY_DB_URL`, `LEARNING_DB_URL` tới đó; migration V5 của learning chạy sạch trên DB mới.
- **Chạy lại `DT-03.http` từ đầu:**

  ```sql
  delete from learning.learning_path_steps;
  delete from learning.learning_paths;
  delete from learning.enrollments;
  delete from learning.candidate_targets;
  ```

  rồi `POST http://localhost:9000/mock/reset` (header `X-Service-Key: dev-key`, request 0). Bằng chứng ở profile-service không bị xoá, nên số `readiness` có thể khác nếu C2 đã có bằng chứng từ trước.
- Đổi tiến độ giả lập ở mock: `PATCH http://localhost:9000/mock/enrollments` (mục 5), **sau khi đã ghi danh**.
- Ví dụ 5: tắt tiến trình mock (cổng 9000) rồi chạy request 8.1 của `DT-03.http`; bật lại để thấy `synced: true`.
- Vé SSO chỉ dùng một lần trong 60 giây: chạy 1a rồi 1b ngay.
- Trên PowerShell đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy. Không dùng `-am spring-boot:run`.
- Test backend: `mvn -f server/pom.xml clean test`.
- Frontend (trong `web/`): `npm run type-check`, `npm run lint`, `npm run build`, `npx playwright test e2e/dt03-learning-path.spec.ts`.

## 10. Ca kiểm thử và tiêu chí nghiệm thu

| # | Ca | Tiêu chí | Test tương ứng |
| --- | --- | --- | --- |
| 1 | Tạo lộ trình (C2 × Java Backend Fresher) | Bước đúng quy tắc: bắt buộc trước, thiếu nhiều trước, tối đa 2 khoá mỗi kỹ năng; 409 trùng, 409 không có bước, 404 chưa chọn mục tiêu, 503 không ghi gì | `LearningPathApiTest`, `LearningPathServiceTest`, `LearningPathSchemaTest`, `LearningPathRepositoryTest`; Playwright: tạo lộ trình, bấm đúp một `POST` |
| 2 | Hoàn thành khoá trong mock rồi mở màn hình | Bước sang `DONE`, % tăng; `DONE` không hạ; profile lỗi thì `current`/`radar` null; 404 khi chưa có lộ trình | `LearningPathGetApiTest`, `LearningPathReconcilerTest`; Playwright: cập nhật tiến độ |
| 3 | Radar | Đúng hai lớp hiện tại và yêu cầu, gồm cả kỹ năng đã đạt | `LearningPathGetApiTest`, `LearningPathMapperTest`; Playwright: radar có chú giải và bảng số, radar null |
| 4 | Đổi mục tiêu | Lộ trình cũ `ARCHIVED` (có `archived_at`) hiện trong lịch sử; `GET` 404; tạo được lộ trình mới; chọn lại cùng mục tiêu thì giữ | `LearningPathTargetChangeApiTest`, `LearningPathHistoryApiTest`, `LearningPathHistoryServiceTest`; Playwright: lịch sử |
| 5 | Hoàn thành 100% bước khi readiness < 100 | Banner chúc mừng kèm kỹ năng còn thiếu và nút tạo mới; readiness 100 thì không có nút | Playwright: banner 100% và readiness 60, readiness 100 |
| 6 | PR | Vào `test`, có cách chạy, dữ liệu mẫu, ảnh màn hình, OpenAPI; một bạn review, mentor duyệt | Mục 12 |

Backend (`server/services/learning-service/src/test/java/com/rikkei/jobs/learning`): `LearningPathSchemaTest`, `LearningPathRepositoryTest`, `LearningPathServiceTest`, `LearningPathApiTest`, `LearningPathGetApiTest`, `LearningPathReconcilerTest`, `LearningPathMapperTest`, `LearningPathTargetChangeApiTest`, `LearningPathHistoryApiTest`, `LearningPathHistoryServiceTest`. Test gateway nằm ở api-gateway.

Frontend: các kịch bản Playwright ở `web/e2e/dt03-learning-path.spec.ts` (API giả, không cần backend) gồm tạo lộ trình, ghi danh, 409/503, cập nhật tiến độ, radar có chú giải và bảng số, radar null, `synced=false`, banner 100%, không có nút khi readiness 100, tạo không có bước, lịch sử sau đổi mục tiêu và lịch sử rỗng, `TARGET_NOT_SET`, menu và nút từ course-suggestions, 390 px không tràn ngang. `dt03-learning-path.visual.spec.ts` chụp ảnh nghiệm thu.

## 11. Trạng thái xác minh

Chỉ ghi điều đã thật sự chạy.

| Hạng mục | Kết quả | Ghi chú |
| --- | --- | --- |
| Chạy thật trên stack sống (2026-12-18, M5 task 6) | đạt | Qua gateway 8080 + identity 8081 (dev), profile 8082 (dev + `PROFILE_DEMO_DATA_ENABLED`), company 8085 (dev), learning 8084 + mock 9000, Postgres docker, DB sạch `rikkei_dt03` (DB local cũ lệch migration, xem mục 9). C2 × Java Backend Fresher: ví dụ 1 (3 bước, `uncovered` SPRING_BOOT/JAVA `SHARED_COURSE`, TESTING `NO_COURSE`, `readiness` 25), 2 (33%, `readiness` 25 → 38), 3 (404, lịch sử `ARCHIVED`, lộ trình ReactJS `atStart` 71, chọn lại giữ nguyên), 4 (100%, 71 → 86, 409 `NO_LEARNING_STEPS`), 5 (mock tắt → 200 `synced:false`, bật lại `synced:true`); lỗi 409/403/401. Số liệu và kết quả điền vào [DT-03.http](DT-03.http) |
| `mvn -f server/pom.xml clean test` | PASS | 2026-12-18, JDK 21.0.13 (Corretto), Maven 3.9.16; BUILD SUCCESS cả 11 module, 0 lỗi, tổng 2388 test (cộng các dòng `Tests run` của từng module) |
| `npm run type-check` | PASS | 2026-12-18, Node v24.19.0; `tsc --noEmit` không lỗi |
| `npm run lint` | PASS | 0 lỗi, 1 cảnh báo có sẵn ở `web/commitlint.config.mjs` (`import/no-anonymous-default-export`), không thuộc DT-03 |
| `npm run build` | PASS | 2026-12-18, Node v24.19.0; build thành công, đã xoá `web/.next` sau khi build |
| Playwright `dt01-gap-analysis`, `dt02-course-suggestions`, `dt03-learning-path`, `dt03-learning-path.visual` | PASS | 2026-12-18; 41 passed, 0 failed (chạy một lần, không phải chạy lại); API giả |
| Ảnh màn hình | đạt, **ảnh API giả** | `docs/screenshots/DT-03/` có 24 ảnh do Playwright chụp bằng API giả, không phải dữ liệu thật từ backend |

## 12. Checklist nộp PR

- [ ] Nhánh `feature/DT-03-learning-path`, PR **vào `test`** (không vào `main`), tiêu đề bắt đầu `[DT-03]`; mô tả PR nêu rõ có sửa thêm gateway (route `/api/v1/me/learning-path`) và migration `V5__learning_paths.sql`
- [x] Có: cách chạy, dữ liệu mẫu, OpenAPI (`dt03-openapi.yaml`), request mẫu `DT-03.http`, ảnh màn hình `docs/screenshots/DT-03/`
- [x] Năm ví dụ nghiệm thu khớp kết quả API; `DONE` không bị hạ; một lộ trình `ACTIVE` mỗi người; đổi mục tiêu lưu trữ lộ trình cũ
- [x] Không chạm `docs/mock-contract.md`, `docs/conventions.md`; không đưa service key ra frontend
- [x] Tự chạy `mvn clean test`, `npm run type-check`, `npm run lint` và `npm run build` rồi điền lại mục 11 (CI frontend chỉ chạy `type-check`)
- [ ] Một bạn trong nhóm review trước, mentor duyệt PR
