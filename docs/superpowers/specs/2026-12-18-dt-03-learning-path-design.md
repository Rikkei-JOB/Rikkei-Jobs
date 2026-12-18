# DT-03: Màn khoảng thiếu hụt và lộ trình học bổ sung

Ngày: 2026-12-18. Trạng thái: **chờ duyệt design** (chưa có plan). Nhánh `feature/DT-03-learning-path` tạo từ `origin/test`.
Phụ thuộc: DT-01 (phân tích khoảng thiếu, mục tiêu), DT-02 (gợi ý khoá, ghi danh, đồng bộ tiến độ). Cả hai đã ở `test`.

## 1. Mục tiêu và lý do

Ứng viên đã biết mình thiếu gì (DT-01) và học khoá nào (DT-02), nhưng chưa có một danh sách có thứ tự để đi theo và thấy mình tiến bao xa. DT-03 sinh **lộ trình** từ hai kết quả đó, theo dõi tiến độ tới vị trí mục tiêu, và giữ lịch sử khi ứng viên đổi mục tiêu.

**Mục tiêu**
- Tạo lộ trình đúng quy tắc thứ tự: kỹ năng bắt buộc trước, thiếu nhiều trước, mỗi kỹ năng 1–2 khoá.
- Bước tự sang `DONE` khi ghi danh tương ứng `COMPLETED`; % hoàn thành tăng theo.
- Đổi mục tiêu thì lộ trình cũ thành `ARCHIVED` (xem lại được), không mất dữ liệu.
- Màn "Lộ trình của tôi": vòng tròn mức sẵn sàng, radar hai lớp (hiện tại / yêu cầu), dòng thời gian bước, thông báo khi hoàn thành.
- Đủ DB, BE, FE trong một PR vào `test`, kèm cách chạy, dữ liệu mẫu, ảnh màn hình, OpenAPI.

**Không làm (non-goals)**
- Gợi ý khoá mới ngoài bảng ánh xạ DT-02; không sửa bảng ánh xạ hay seed khoá (TESTING vẫn chưa có khoá).
- Thông báo email hoặc chuông; "thông báo" ở đây chỉ là banner trên màn hình.
- Sửa mock, `docs/mock-contract.md`, `docs/conventions.md`.
- Tự sinh lộ trình mới khi đổi mục tiêu (xem mục 5, quyết định 2).

**Anti-goal:** lộ trình báo sai tiến độ: bước `DONE` mà khoá chưa hoàn thành, bước kẹt `TODO` dù khoá đã xong, hai lộ trình `ACTIVE` cùng lúc, hoặc lộ trình của mục tiêu cũ vẫn hiện như đang chạy. Banner "hoàn thành" không được làm ứng viên tưởng đã đủ điều kiện khi readiness còn thiếu.

## 2. Hiện trạng đã đọc

- `learning-service` (8084, schema `learning`): Flyway V1–V4. `GapAnalysisServiceImpl.analyze` tính `readiness` và chỉ trả kỹ năng `gap > 0`; `GapCalculator` có đủ mọi kỹ năng của mục tiêu nhưng bị lọc trước khi trả. `GapResultWriter` ghi cả dòng `gap = 0` vào `gap_results`.
- `CourseSuggestionServiceImpl.suggestions` đã làm đúng việc khó: gọi DT-01, khớp mapping theo bậc hiện tại, lọc khoá không có trên LMS, gắn ghi danh. DT-03 tái dùng nó chứ không viết lại.
- `candidate_targets` mỗi người một dòng; `CandidateTargetServiceImpl.setTarget` ghi đè luôn (vị trí hoặc JD).
- `enrollments` khoá duy nhất `(user_id, lms_course_id)`, mỗi dòng gắn **một** `skill_id`; bằng chứng DT-02 chỉ ghi cho kỹ năng đó. `EnrollmentRefreshServiceImpl.syncOne` là nơi duy nhất đặt `COMPLETED` (cùng job đêm). Mock chỉ đổi trạng thái qua `PATCH /mock/enrollments`, nên ta chỉ biết khoá xong sau một lần đồng bộ.
- Seed V4: mỗi kỹ năng đúng một khoá, và hai kỹ năng có thể dùng chung một khoá (JAVA/OOP cùng `LMS-C-JAVA-02`, SPRING_BOOT/REST_API cùng `LMS-C-SPRING-01`, REACTJS/JAVASCRIPT, DOCKER/LINUX).
- Gateway route `learning` liệt kê từng đường `me/...`; cần thêm đường mới. Lỗi riêng ở `LearningErrorCode`.
- `web/`: có mẫu hoàn chỉnh cho DT-01/DT-02 (`components/gap-analysis`, `components/course-suggestions`, `hooks/`, `services/`, `interface/`). Chưa có thư viện biểu đồ. Playwright đã dùng cho DT-01.

## 3. Các hướng đã cân nhắc (đã chọn C)

| Cách | Nội dung | Đánh đổi |
| --- | --- | --- |
| A | Tính trạng thái bước khi đọc, không ghi DB | Không đụng DT-01/02, nhưng `status`/`done_at` trong DB không phản ánh sự thật |
| B | Chỉ móc sự kiện (khi enrollment `COMPLETED`, khi đổi mục tiêu) | DB luôn đúng khi móc chạy, nhưng móc lỗi giữa chừng thì lộ trình lệch mãi |
| **C (chọn)** | Móc sự kiện làm đường chính, cộng bước `reconcile` idempotent chạy đầu mỗi `GET`/`POST` | Hơn A, B về độ tin cậy; thêm một lớp code mới nhưng nằm gọn trong module mới |

Bạn làm cả mã DT, DG, DN nên việc sửa `EnrollmentRefreshServiceImpl`, `EnrollmentServiceImpl`, `CandidateTargetServiceImpl`, `GapAnalysisServiceImpl` không bị coi là rủi ro chéo nhóm. Mọi thay đổi vào code cũ là cộng thêm (additive), không đổi hợp đồng đang chạy.

## 4. Thiết kế

### 4.1 DB (`V5__learning_paths.sql`, chạy được trên PostgreSQL và H2)

| Bảng | Cột | Ghi chú |
| --- | --- | --- |
| `learning_paths` | `id UUID PK`, `user_id UUID`, `target_type` (`POSITION`\|`JOB`), `target_id UUID`, `readiness_at_start INTEGER` (CHECK 0..100), `status` (`ACTIVE`\|`ARCHIVED`), `created_at`, **`archived_at NULL`** | `archived_at` là thêm so với đề (quyết định của tôi) để hiện lịch sử đúng thứ tự. Index `(user_id, created_at DESC)` |
| `learning_path_steps` | `path_id UUID FK`, `step_order INTEGER`, `skill_id UUID`, `lms_course_id VARCHAR(100)`, **`mandatory BOOLEAN`**, `status` (`TODO`\|`DOING`\|`DONE`), `done_at NULL`, PK `(path_id, step_order)` | `mandatory` là thêm so với đề (quyết định của tôi) để `GET` không phụ thuộc profile-service. FK về `learning_paths` (cùng service, `ON DELETE CASCADE`). `step_order` bắt đầu từ 1. CHECK `done_at` có đúng khi `DONE`. UNIQUE `(path_id, lms_course_id)` |

Một người chỉ có **một** lộ trình `ACTIVE`. H2 không có unique index một phần, nên builder chọn cách chạy được trên cả hai CSDL (gợi ý: cột `active_user_id UUID NULL` bằng `user_id` khi `ACTIVE` và NULL khi `ARCHIVED`, kèm UNIQUE). Vi phạm khoá bắt thành 409.

`target_type`/`target_id` dùng lại `TargetType` và id của DT-01. Không có FK sang `candidate_targets`, `skill_course_mappings`, `enrollments` (khoá ghép theo `(user_id, lms_course_id)` ở tầng service, như DT-02).

### 4.2 Sinh lộ trình (`POST /me/learning-path`)

1. Lấy mục tiêu đã lưu (404 `TARGET_NOT_SET` nếu chưa chọn). Chạy `reconcile` trước (đóng lộ trình lệch mục tiêu).
2. Gọi `GapAnalysisService.analyze` **một lần** (`GapAnalysisResponse` có `readiness` và `mandatory`), rồi `CourseSuggestionService.suggestionsFor(userId, gap)` (tách mới từ `suggestions`, nhận sẵn kết quả phân tích, không gọi lại profile-service) để dựng khoá khớp bậc. Lấy `gap.readiness()` làm `readiness_at_start`. `CourseSuggestionResponse` không có `readiness` nên không lấy từ đó.
3. Sắp kỹ năng thiếu: **bắt buộc trước**, rồi `gap` giảm dần, hoà thì theo mã kỹ năng tăng dần (ổn định). `mandatory` lấy từ `GapItemResponse`, ghép với gợi ý khoá theo `skillId`; không thêm trường vào DTO của DT-02.
4. Mỗi kỹ năng lấy tối đa **2** khoá khớp bậc, **khoá nhẹ bậc hơn đứng trước** (`level_from` tăng dần, rồi mã khoá). Khoá đã được kỹ năng ưu tiên cao hơn lấy rồi thì **không lặp lại** (một khoá, một ghi danh, một bước).
5. Gán `step_order` tuần tự từ 1. Trạng thái ban đầu theo ghi danh sẵn có: chưa ghi danh `TODO`, đang học `DOING`, đã `COMPLETED` thì `DONE` (`done_at` lấy từ `completed_at`).
6. Ghi lộ trình và các bước trong một transaction (HTTP xong hết trước khi ghi, như `GapResultWriter`).

Kỹ năng thiếu mà không vào được bước nào nằm trong danh sách `uncovered` của response, kèm lý do `NO_COURSE` (không khoá khớp bậc hoặc LMS không có khoá) hoặc `SHARED_COURSE` (khoá duy nhất đã dùng cho kỹ năng khác). Lỗi: 409 `LEARNING_PATH_ACTIVE` nếu đã có lộ trình `ACTIVE` cùng mục tiêu và chưa hoàn thành (lộ trình đã 100% bước thì `POST` lưu trữ nó rồi tạo lộ trình mới từ khoảng thiếu còn lại; phần lưu trữ này làm ở M3, ở M1 mọi lộ trình `ACTIVE` đều trả 409); 409 `NO_LEARNING_STEPS` nếu không có bước nào (đã đạt hết, hoặc không có khoá bù); 503 `EXTERNAL_UNAVAILABLE` khi DT-01/LMS lỗi, không ghi gì.

### 4.3 Đọc lộ trình (`GET /me/learning-path`)

Đầu request: `reconcile`, sau đó **đồng bộ ghi danh tốt nhất có thể** (`EnrollmentRefreshService.sync`; lỗi LMS chỉ log, trả `synced: false`), rồi `reconcile` lần nữa nếu có thay đổi. Cách này để "hoàn thành khoá trong mock thì bước sang DONE" xảy ra khi người dùng mở màn hình, không phải chờ job đêm.

Response `LearningPathResponse`:
- `id`, `status`, `target` (`TargetResponse`), `createdAt`.
- `progress`: `{done, total, percent}`; `percent` = `done / total × 100` làm tròn nửa lên thành số nguyên. Hoàn thành khi `percent == 100`.
- `readiness`: `{atStart, current}`; `current` tính lại từ DT-01. Profile-service lỗi thì `current: null` và `radar: null`, các bước vẫn trả (quyết định của tôi, khác DT-01 vốn trả 503, vì phần cốt lõi của màn hình không phụ thuộc điểm).
- `radar`: danh sách **mọi** kỹ năng của mục tiêu `{skill, current, required}`, kể cả kỹ năng đã đạt (cần mở rộng đầu ra của `GapAnalysisService`, cộng thêm, vì hiện hàm chỉ trả `gap > 0`).
- `steps`: `{order, skill, mandatory, course:{lmsCourseId, name, lessonHint}, status, doneAt, enrollment:{status, progress, score}|null}`. Tên khoá lấy từ `course_name` của mapping (không gọi LMS để dựng danh sách), như `GET /me/enrollments` của DT-02.
- `uncovered`: như mục 4.2, tính tại lúc đọc từ phân tích hiện tại.
- `synced`: boolean.

404 `LEARNING_PATH_NOT_FOUND` khi chưa có lộ trình `ACTIVE`. Thêm `GET /me/learning-path/history` (quyết định của tôi, đề không có nhưng "lộ trình cũ vào lịch sử" cần đọc được): danh sách lộ trình `ARCHIVED`, mới nhất trước, mỗi mục `{id, target, createdAt, archivedAt, readinessAtStart, progress}`, không có `radar`.

### 4.4 Cập nhật trạng thái: móc sự kiện và `reconcile`

Ba điểm móc, tất cả cộng thêm vào code cũ và bọc try/catch để lỗi của DT-03 **không bao giờ làm hỏng** luồng DT-02 hay đổi mục tiêu (chỉ log WARN; `reconcile` sẽ sửa lần sau):
1. `EnrollmentServiceImpl.enroll`, sau khi lưu: bước khớp `(user, lms_course_id)` từ `TODO` sang `DOING`.
2. `EnrollmentRefreshServiceImpl.syncOne`, sau khi lưu dòng `COMPLETED`: bước khớp sang `DONE`, `done_at` = `completed_at`.
3. `CandidateTargetServiceImpl.setTarget`, sau khi lưu mục tiêu mới: nếu có lộ trình `ACTIVE` khác `(target_type, target_id)` thì `ARCHIVED`, đặt `archived_at`. Chọn lại đúng mục tiêu hiện tại thì giữ nguyên.

`reconcile(userId)` (idempotent, một transaction, **không gọi HTTP**):
- Lộ trình `ACTIVE` lệch `candidate_targets` thì `ARCHIVED`.
- Với mỗi bước chưa `DONE`: có ghi danh `COMPLETED` thì `DONE` (`done_at` = `completed_at`, hoặc giờ hiện tại nếu null); có ghi danh `ENROLLED`/`IN_PROGRESS` thì `DOING`; không có thì `TODO`.
- `DONE` không bao giờ bị hạ.

`DONE` chỉ dựa vào trạng thái ghi danh `COMPLETED`, không chờ bằng chứng sang profile-service (`evidence_synced_at`) để % tiến độ không bị kẹt khi profile lỗi. Hệ quả có chủ ý: 100% bước **chưa chắc** là readiness 100 (điểm khoá thấp, hoặc còn kỹ năng `uncovered`).

### 4.5 Phân quyền và lỗi

Mọi endpoint `@PreAuthorize(Roles.CANDIDATE)`, người gọi lấy từ JWT, dữ liệu chỉ của chính người gọi (không nhận `userId` từ client). Lỗi dạng `{code, message}` tiếng Việt; thêm vào `LearningErrorCode`: `LEARNING_PATH_NOT_FOUND` (404), `LEARNING_PATH_ACTIVE` (409), `NO_LEARNING_STEPS` (409). Gateway thêm `/api/v1/me/learning-path` và `/api/v1/me/learning-path/**` vào route `learning`.

### 4.6 Giao diện

Trang `/candidate/learning-path`. Menu đã có mục "Lộ trình" trỏ `/candidate/roadmap` (trang tạm), nên **đổi `href` sang `/candidate/learning-path`** (đã chốt) ở ba chỗ: `ROLE_MENU.CANDIDATE` trong `web/src/config/menu.ts`, `ITEM_HINT` trong `web/src/app/(pages)/(app)/[role]/page.tsx`, và `web/src/app/components/layout/public-header.tsx`; đổi nhãn thành "Lộ trình của tôi". Không thêm mục menu thứ hai. Thêm nút dẫn từ `/candidate/course-suggestions`. Theo cấu trúc DT-01/DT-02: `interface/`, `services/`, `hooks/` (TanStack Query), `components/learning-path/`.

```
┌ Lộ trình của tôi — Java Backend Fresher ─────────────┐
│  (  ◯ 50% )  Mức sẵn sàng 50% (lúc tạo: 25%)         │
│  Radar: kỹ năng hiện tại ▒ vs yêu cầu ░               │
│  Tiến độ lộ trình 2/4 bước                             │
│  ●─ 1. OOP        [Bắt buộc]  Hoàn thành               │
│  ◐─ 2. REST_API   [Bắt buộc]  Đang học 40%  [Tiếp tục]│
│  ○─ 3. DOCKER                 Chưa học     [Ghi danh] │
│  Chưa có khoá bù: TESTING                              │
│  Lịch sử lộ trình ▾                                    │
└────────────────────────────────────────────────────────┘
```

- Vòng tròn hiện `readiness.current` (đủ rõ nhãn "Mức sẵn sàng"); thanh nhỏ hiện `progress.percent`.
- Radar hai lớp, có chú giải và bảng số cho người dùng đọc (không chỉ màu). Khi `radar` là `null` hiện thông báo thay vì vẽ rỗng.
- Nút **Ghi danh** gọi `POST /me/enrollments` của DT-02 (kỹ năng và khoá lấy từ bước); **Tiếp tục học** mở khoá bên LMS nếu có link, ngược lại chỉ hiện tiến độ. Sau mỗi thao tác refetch `GET` lộ trình.
- Banner khi `percent == 100`: "Bạn đã hoàn thành lộ trình". Nếu `readiness.current < 100` thì thêm danh sách kỹ năng còn thiếu và nút "Tạo lộ trình mới" (gọi `POST`, lộ trình cũ đã 100% được lưu trữ). Khi chưa có lộ trình `ACTIVE` (chưa tạo, hoặc vừa đổi mục tiêu) màn hình hiện nút "Tạo lộ trình".
- Radar dùng chart của shadcn trên `recharts`. Cần override `react-is` khớp React 19 (theo hướng dẫn React 19 của shadcn) và kiểm tra bản `immer` (nguồn bên thứ ba nói `recharts` 3.6+ cần `immer` ≥ 11.0.1, chưa kiểm với bản cài thật). Nếu vướng thì vẽ SVG radar thủ công (hai đa giác, khoảng 80 dòng). Quyết định ở task đầu M4.

## 5. Quyết định của tôi (cần bạn kiểm)

1. **Một khoá, một bước.** Khoá dùng chung cho hai kỹ năng (JAVA/OOP...) chỉ thành một bước, gắn kỹ năng ưu tiên cao hơn; kỹ năng kia vào `uncovered` với lý do `SHARED_COURSE`. Lý do: ghi danh khoá duy nhất theo `(user, khoá)` và bằng chứng DT-02 chỉ ghi cho một kỹ năng, nên hai bước cùng khoá sẽ không bao giờ ghi danh riêng được.
2. **Đổi mục tiêu chỉ lưu trữ lộ trình cũ, không tự tạo lộ trình mới.** Đề nói "tạo lộ trình mới"; tôi hiểu là ứng viên bấm tạo (`POST`) sau khi đổi, vì sinh lộ trình cần gọi LMS và profile-service, không nên nằm trong luồng đổi mục tiêu. Nếu bạn muốn tự sinh ngay khi đổi, đó là thay đổi ở M3.
3. `GET` đồng bộ ghi danh với LMS (tốt nhất có thể), có thể chậm tới 5 giây khi LMS treo; đổi lại không cần chờ job đêm.
4. `readiness.current` và `radar` thành `null` khi profile lỗi, thay vì 503.
5. Thêm `archived_at`, endpoint `history`, và `uncovered`, không có trong đề.
6. `readiness_at_start` chụp lúc tạo, không cập nhật sau đó.

## 6. Milestone

Mỗi milestone chạy và test được riêng, theo thứ tự M1 → M5. **Không milestone nào chạm `docs/mock-contract.md` hay `docs/conventions.md`.** Nếu trong lúc làm phát sinh, dừng và hỏi bạn.

**M1. DB và sinh lộ trình** (kiểm bằng test tích hợp H2 + `curl`)
1. `V5__learning_paths.sql`, test schema (CHECK, FK, ràng buộc một `ACTIVE`).
2. Entity `LearningPath`, `LearningPathStep`, enum trạng thái, repository.
3. Quy tắc sắp thứ tự và chọn khoá thuần Java (`PathPlanner`), test đơn vị đủ biên: bắt buộc trước, `gap` giảm dần, hoà theo mã, tối đa 2 khoá, bỏ khoá trùng.
4. Tách `CourseSuggestionService.suggestionsFor(userId, gap)` khỏi `suggestions` (không đổi hành vi DT-02), để chỉ gọi phân tích một lần.
5. `LearningPathService.create` + mapper + DTO + `LearningErrorCode` mới. M1 trả 409 với mọi lộ trình `ACTIVE` đang có.
6. `POST /me/learning-path` (controller, quyền CANDIDATE) và gateway route.
7. Test tích hợp: thứ tự đúng, 409 trùng, 409 không có bước, 404 chưa chọn mục tiêu, 503 LMS lỗi không ghi gì.

**M2. Đọc lộ trình, tiến độ, tự DONE** (kiểm bằng test + chạy mock `PATCH /mock/enrollments`)
1. Mở rộng `GapAnalysisService` trả kỹ năng đã đạt cho radar (cộng thêm), test.
2. `reconcile` idempotent + test (`DONE` không hạ, `done_at`, `DOING`).
3. Móc vào `EnrollmentRefreshServiceImpl.syncOne` và `EnrollmentServiceImpl.enroll`, bọc lỗi, test lỗi móc không làm hỏng DT-02.
4. `LearningPathResponse` + tính `progress.percent`, `readiness`, `radar`, `uncovered`.
5. `GET /me/learning-path` (đồng bộ ghi danh tốt nhất có thể, `synced`).
6. Test tích hợp: hoàn thành khoá trong mock rồi `GET` thì bước `DONE` và % tăng; profile lỗi thì `current`/`radar` null; 404 khi chưa có lộ trình.

**M3. Đổi mục tiêu và lịch sử** (kiểm bằng test tích hợp luồng đổi mục tiêu)
1. Móc `CandidateTargetServiceImpl.setTarget` lưu trữ lộ trình lệch, bọc lỗi.
2. `reconcile` lưu trữ lộ trình lệch mục tiêu (đường tự lành khi móc lỗi), test.
3. `GET /me/learning-path/history` + DTO.
4. Xử lý tranh chấp: hai `POST` đồng thời thì một thắng, một nhận 409.
5. Test: đổi mục tiêu thì cũ `ARCHIVED` (có `archived_at`), `GET` 404, `POST` mới tạo được lộ trình mới; chọn lại cùng mục tiêu thì giữ.

**M4. Màn "Lộ trình của tôi"** (kiểm bằng `type-check`, `lint`, `build`, Playwright)
1. Quyết định thư viện radar (thử `recharts`, dự phòng SVG), cài đặt và override.
2. `interface/`, `services/`, `hooks/` cho lộ trình, lịch sử, tạo.
3. Vòng tròn mức sẵn sàng và thanh tiến độ.
4. Radar hai lớp, chú giải, bảng số, trạng thái `null`.
5. Dòng thời gian bước, nút Ghi danh / Tiếp tục học, refetch sau thao tác.
6. Trạng thái rỗng (chưa có lộ trình, nút tạo), banner 100% (kể cả khi readiness chưa đủ), lịch sử.
7. Trang `/candidate/learning-path`, đổi `href` và nhãn mục menu cũ `/candidate/roadmap` ở ba chỗ (xem 4.6), nút dẫn từ `/candidate/course-suggestions`.
8. Playwright cho các kịch bản chính (tạo, hoàn thành khoá, đổi mục tiêu).

**M5. Hoàn thiện nộp PR**
1. `dt03-openapi.yaml` và cập nhật `@Operation` trên controller.
2. `docs/api/DT-03-learning-path.md` (cách chạy, dữ liệu mẫu, ví dụ nghiệm thu, bảng xác minh) và `DT-03.http`.
3. Dữ liệu mẫu: ca C2 × Java Backend Fresher, thao tác `PATCH /mock/enrollments`, kết quả kỳ vọng.
4. Chạy thật toàn luồng trên stack sống, ghi kết quả vào mục xác minh.
5. Ảnh màn hình vào `docs/screenshots/`.
6. `mvn clean test`, `npm run type-check`/`lint`/`build` sạch.
7. Mô tả PR: tiêu đề `[DT-03] ...`, vào `test`, cách chạy, dữ liệu mẫu, ảnh.

## 7. Nghiệm thu

| # | Ca | Kết quả kỳ vọng |
| --- | --- | --- |
| 1 | Tạo lộ trình (C2 × Java Backend Fresher) | Bước đúng quy tắc: bắt buộc trước, thiếu nhiều trước, tối đa 2 khoá mỗi kỹ năng |
| 2 | Hoàn thành khoá trong mock rồi mở màn hình | Bước sang `DONE`, % tăng |
| 3 | Radar | Đúng hai lớp: hiện tại và yêu cầu, gồm cả kỹ năng đã đạt |
| 4 | Đổi mục tiêu | Lộ trình cũ `ARCHIVED` hiện trong lịch sử; tạo được lộ trình mới |
| 5 | Hoàn thành 100% bước khi readiness < 100 | Banner chúc mừng kèm kỹ năng còn thiếu |
| 6 | PR | Vào `test`, có cách chạy, dữ liệu mẫu, ảnh màn hình, OpenAPI; một bạn review, mentor duyệt |

## 8. Việc để builder quyết

Cách đảm bảo một lộ trình `ACTIVE` chạy được trên H2; chi tiết giao diện (màu, khoảng cách) theo mẫu DT-01/DT-02; thứ tự chạy `reconcile` và `sync` miễn không gọi HTTP trong transaction.
