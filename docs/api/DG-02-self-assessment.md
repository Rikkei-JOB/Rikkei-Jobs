# DG-02 · Ứng viên tự đánh giá và so sánh với kết quả đo

| Mục | Giá trị |
| --- | --- |
| Mã task | DG-02 |
| Service | `assessment-service` (8087) qua `api-gateway` (8080); gọi nội bộ `profile-service` (8082) và `learning-service` (8084) |
| Frontend | `/candidate/self-assessment` và `/candidate/skill-comparison`; mục menu "Tự đánh giá" và "So sánh năng lực"; liên kết "Tự đánh giá kỹ năng" ở `/candidate/profile` |
| Phụ thuộc | HS-01 (`skill_scores`, bằng chứng `SELF`), HS-02 (kỹ năng tự khai), DG-01 (mẫu phiếu và tiêu chí đánh giá), DT-01 (mục tiêu của ứng viên) |
| OpenAPI | [dg02-openapi.yaml](dg02-openapi.yaml) |
| Request mẫu | [DG-02.http](DG-02.http) (đặt lại dữ liệu mẫu: [dg02-demo-reset.sql](fixtures/dg02-demo-reset.sql)) |
| Thiết kế | [spec DG-02](../superpowers/specs/2026-12-08-dg-02-self-assessment-design.md) |

## 1. Mục tiêu và ngoài phạm vi

Cho ứng viên tự chấm điểm 0–100 trên từng kỹ năng theo cùng khung tiêu chí đánh giá của mentor (DG-01) — ưu tiên khung gắn với vị trí mục tiêu (DT-01), chưa có thì dùng khung mặc định — rồi so sánh với điểm đo đã xác minh (`verified_score`) để nhận biết mình tự đánh giá đúng, cao hơn hay thấp hơn thực tế. Mỗi lần gửi được lưu vào `assessment-service` (tối đa 1 lần trong cửa sổ trượt 7 ngày) và đồng bộ gộp vào `skill_scores.self_score` của `profile-service`.

Ngoài phạm vi:

- Lịch sử hoặc biểu đồ biến thiên theo thời gian của các lần tự đánh giá (dữ liệu đã lưu theo từng lần gửi, chưa có API hay màn hình tra cứu lịch sử).
- Cho mentor, HR hoặc cán bộ xem kết quả tự đánh giá và màn so sánh của ứng viên.
- Sửa form tự khai kỹ năng HS-02 hoặc giao diện quản trị mẫu phiếu NT-12.

## 2. Cơ sở dữ liệu

Schema `assessment`, migration `V4__self_assessments.sql` (thêm cột `target_position_code` và ba bảng mới) và `V5__seed_position_templates.sql` (gắn mã vị trí cho mẫu Java Backend và seed ba mẫu mới theo vị trí). SQL dùng `TIMESTAMP WITH TIME ZONE` và không ghi cứng tên schema để chạy được trên cả PostgreSQL lẫn H2 `MODE=PostgreSQL`. Sơ đồ đầy đủ ở [erd.md](../database/erd.md).

| Bảng | Cột và kiểu chính | Khoá, ràng buộc và chỉ mục |
| --- | --- | --- |
| `evaluation_templates` (mở rộng ở `V4`) | Thêm `target_position_code VARCHAR(100)` (`NULL` khi không ràng buộc vị trí) | Chỉ mục `idx_evaluation_templates_target_position_code (target_position_code)`. Khớp với `target_positions.code` của `learning-service`, không đặt khoá ngoại chéo service |
| `self_assessments` | `id UUID NOT NULL`, `user_id UUID NOT NULL`, `template_id UUID NOT NULL`, `submitted_at TIMESTAMP WITH TIME ZONE NOT NULL` | PK `(id)`; FK `fk_self_assessments_template (template_id) REFERENCES evaluation_templates(id)`; chỉ mục `idx_self_assessments_user_submitted (user_id, submitted_at DESC)`. `user_id` tham chiếu logic tới `users.id` của `identity-service` (không FK vật lý) |
| `self_assessment_scores` | `assessment_id UUID NOT NULL`, `skill_id UUID NOT NULL`, `score INTEGER NOT NULL`, `note TEXT` | PK `(assessment_id, skill_id)`; FK `fk_self_assessment_scores_assessment (assessment_id) REFERENCES self_assessments(id) ON DELETE CASCADE`; `CHECK (score BETWEEN 0 AND 100)`. `skill_id` là UUID danh mục kỹ năng của `profile-service` (không FK chéo service) |
| `self_assessment_locks` | `user_id UUID NOT NULL` | PK `(user_id)` (không FK chéo service). Tối đa một dòng mỗi ứng viên, dùng khoá ghi `SELECT ... FOR UPDATE` để tuần tự hoá các lần gửi đồng thời (kể cả lần gửi đầu tiên khi chưa có bản ghi trong `self_assessments`) |

Danh sách 5 mẫu phiếu seed sau `V2` và `V5` (mọi tiêu chí có `weight = 1.0`, chỉ dùng các mã kỹ năng gốc đã có ánh xạ điểm đo):

| ID mẫu | Tên mẫu | `context` | `target_position_code` | Mã kỹ năng (`sort_order` tăng dần) | Nguồn seed |
| --- | --- | --- | --- | --- | --- |
| `a1000000-0000-0000-0000-000000000001` | Java Backend – Thực tập | `INTERNSHIP` | `JAVA_BACKEND_FRESHER` | `JAVA`, `SPRING_BOOT`, `SQL`, `GIT`, `TEAMWORK` | `V2` tạo mẫu, `V5` gắn mã vị trí |
| `a1000000-0000-0000-0000-000000000002` | Phỏng vấn kỹ thuật chung | `INTERVIEW` | `NULL` (**mẫu mặc định**) | `OOP`, `DSA`, `SQL`, `COMMUNICATION`, `TEAMWORK` | `V2` |
| `a1000000-0000-0000-0000-000000000003` | Frontend ReactJS – Thực tập | `INTERNSHIP` | `FRONTEND_REACT_FRESHER` | `HTML_CSS`, `JAVASCRIPT`, `REACTJS`, `CLEAN_CODE`, `GIT` | `V5` |
| `a1000000-0000-0000-0000-000000000004` | Tester – Thực tập | `INTERNSHIP` | `TESTER` | `TESTING`, `SQL`, `REST_API`, `COMMUNICATION`, `AGILE` | `V5` |
| `a1000000-0000-0000-0000-000000000005` | Fullstack – Thực tập | `INTERNSHIP` | `FULLSTACK` | `JAVA`, `SPRING_BOOT`, `SQL`, `JAVASCRIPT`, `REACTJS`, `REST_API`, `GIT` | `V5` |

## 3. API

Các endpoint công khai đi qua `api-gateway` tại `http://localhost:8080/api/v1` (gateway bỏ `/api/v1` trước khi chuyển tới `assessment-service` cổng 8087). Người gọi luôn lấy từ claim `sub` trong JWT, không nhận `userId` từ client. Khi thành công trả thẳng DTO; lỗi theo dạng `{code, message, errors?}` tiếng Việt. Hợp đồng đầy đủ ở [dg02-openapi.yaml](dg02-openapi.yaml).

| Endpoint | Quyền | Thành công | Mã lỗi |
| --- | --- | --- | --- |
| `GET /me/self-assessment/template` | `CANDIDATE` | `200` `SelfAssessmentTemplate` `{templateId, name, isDefault, target, nextAllowedAt, skills}` | `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD`, `404 NOT_FOUND` (không có khung mặc định đang bật hoặc khung không còn kỹ năng khả dụng), `503 EXTERNAL_UNAVAILABLE` |
| `POST /me/self-assessments` | `CANDIDATE` | `201` `SelfAssessmentCreated` `{id, templateId, submittedAt, nextAllowedAt}` | `400 VALIDATION_ERROR` (điểm không nguyên / ngoài `0..100`, `note` > 1000 ký tự, thiếu/thừa/trùng `skillId`), `400 BAD_REQUEST` (mẫu đã tắt, JSON sai định dạng, hoặc `profile-service` từ chối dữ liệu), `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD`, `404 NOT_FOUND` (mẫu không tồn tại hoặc không còn kỹ năng khả dụng), `409 SELF_ASSESSMENT_TOO_SOON`, `503 EXTERNAL_UNAVAILABLE` |
| `GET /me/skill-comparison` | `CANDIDATE` | `200` `SkillComparisonItem[]` `[{skill:{id, code, name}, measured, self, gap, flag}]` | `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD`, `503 EXTERNAL_UNAVAILABLE` |
| `POST /internal/profiles/{userId}/self-scores` *(nội bộ `profile-service` 8082, **không qua gateway**)* | JWT `CANDIDATE` (`sub == userId`) **kèm** `X-Internal-Key` | `200` `SkillProfileView[]` (cùng cấu trúc `GET /profiles/me/skills` ở [hs01-openapi.yaml](hs01-openapi.yaml)) | `400 BAD_REQUEST` (mảng rỗng/chứa `null`, điểm ngoài `0..100` hoặc quá 6 chữ số thập phân, kỹ năng trùng/không tồn tại/đã tắt, `userId` không phải UUID), `401 UNAUTHORIZED` (thiếu/sai JWT, hoặc `X-Internal-Key` thiếu/sai/cấu hình rỗng), `403 FORBIDDEN` (sai vai trò, `userId` khác `sub`, hoặc `MUST_CHANGE_PASSWORD`) |
| `GET /evaluation-templates` *(bổ sung trường)* | `MENTOR`, `ADMIN` | `200` `EvaluationTemplate[]` (bổ sung `targetPositionCode`) | `400 BAD_REQUEST` (`context` sai), `401 UNAUTHORIZED`, `403 FORBIDDEN` |
| `GET /admin/evaluation-templates` *(bổ sung trường)* | `ADMIN` | `200` `EvaluationTemplate[]` (bổ sung `targetPositionCode`; `inUse` tính cả `self_assessments`) | `401 UNAUTHORIZED`, `403 FORBIDDEN` |
| `POST /admin/evaluation-templates` *(bổ sung trường)* | `ADMIN` | `201` `EvaluationTemplate` (nhận `targetPositionCode` tuỳ chọn `[A-Za-z0-9_]{0,100}`) | `400 VALIDATION_ERROR`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `409 CONFLICT`, `503 EXTERNAL_UNAVAILABLE` |
| `PUT /admin/evaluation-templates/{id}` *(bổ sung trường)* | `ADMIN` | `200` `EvaluationTemplate` (không gửi hoặc gửi `null` thì giữ `targetPositionCode` cũ; gửi `""` để xoá về `null`) | `400 VALIDATION_ERROR`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `404 NOT_FOUND`, `409 CONFLICT`, `503 EXTERNAL_UNAVAILABLE` |

### Endpoint nội bộ `POST /internal/profiles/{userId}/self-scores`

- **Không qua gateway:** `api-gateway` không định tuyến `/internal/**`; `assessment-service` gọi thẳng `profile-service` ở `http://localhost:8082` (cấu hình qua `PROFILE_SERVICE_URL`).
- **Xác thực kép bắt buộc:** `ProfileSecurityConfig` yêu cầu JWT hợp lệ trên mọi request, đồng thời `InternalSelfScoresController` kiểm tra `X-Internal-Key` bằng phép so sánh hằng thời gian (`MessageDigest.isEqual`) với `app.profile.internal-service-key` (`INTERNAL_SERVICE_KEY`, mặc định `dev-internal-key`). Nếu khoá cấu hình trên server để rỗng/khoảng trắng hoặc header thiếu/sai thì từ chối với `401 UNAUTHORIZED`. Claim `sub` trong JWT phải có vai trò `CANDIDATE` và trùng `userId` trên đường dẫn, khác thì trả `403 FORBIDDEN`.
- **Body:** mảng JSON không rỗng `[{skillId, score}]` (dùng tên trường `score`, khác `selfScore` của API tự khai HS-02).

### Liên service

| Từ | Tới | Endpoint đích | Bảo vệ và timeout | Khi lỗi |
| --- | --- | --- | --- | --- |
| `assessment` (8087) | `learning` (8084) | `GET /me/target`, `GET /target-positions` | Chuyển tiếp `Authorization` của ứng viên; connect 3s, read 5s, không thử lại | Ghi log cảnh báo và rơi về khung mặc định (**không** trả 503) |
| `assessment` (8087) | `profile` (8082) | `GET /skills`, `GET /profiles/me/skills`, `POST /internal/profiles/{userId}/self-scores` | `GET /skills` công khai nội bộ; `/profiles/me/skills` chuyển tiếp `Authorization`; `/internal/...` gửi cả `Authorization` và `X-Internal-Key`; connect 5s, read 10s, không thử lại | `503 EXTERNAL_UNAVAILABLE` (rollback giao dịch nếu đang gửi tự đánh giá) |

### Ví dụ phản hồi thật

`GET /me/self-assessment/template` (ứng viên C1 đã chọn vị trí mục tiêu `Java Backend Fresher`):

```json
{
  "templateId": "a1000000-0000-0000-0000-000000000001",
  "name": "Java Backend – Thực tập",
  "isDefault": false,
  "target": {
    "type": "POSITION",
    "name": "Java Backend Fresher"
  },
  "nextAllowedAt": null,
  "skills": [
    {
      "skillId": "00000000-0000-0000-0001-000000000001",
      "code": "JAVA",
      "name": "Java",
      "description": "Nắm vững Java và viết mã đúng, rõ ràng"
    },
    {
      "skillId": "00000000-0000-0000-0001-000000000002",
      "code": "SPRING_BOOT",
      "name": "Spring Boot",
      "description": "Xây dựng được chức năng với Spring Boot"
    },
    {
      "skillId": "00000000-0000-0000-0001-000000000003",
      "code": "SQL",
      "name": "SQL",
      "description": "Viết truy vấn SQL và thiết kế bảng hợp lý"
    },
    {
      "skillId": "00000000-0000-0000-0001-000000000004",
      "code": "GIT",
      "name": "Git",
      "description": "Dùng Git đúng quy trình (nhánh, commit, pull request)"
    },
    {
      "skillId": "00000000-0000-0000-0001-000000000019",
      "code": "TEAMWORK",
      "name": "Làm việc nhóm",
      "description": "Phối hợp và chia sẻ công việc trong nhóm"
    }
  ]
}
```

`POST /me/self-assessments` — phản hồi `201 Created` của C1:

```json
{
  "id": "108c0bd7-9fbe-4e20-81e6-4217434c5a6f",
  "templateId": "a1000000-0000-0000-0000-000000000001",
  "submittedAt": "2026-12-10T02:20:06.052774Z",
  "nextAllowedAt": "2026-12-17T02:20:06.052774Z"
}
```

`POST /me/self-assessments` — phản hồi `409 Conflict` khi C1 gửi lại ngay trong 7 ngày (`nextAllowedAt` xuất hiện ở cả cấp ngoài lẫn `errors.nextAllowedAt`):

```json
{
  "code": "SELF_ASSESSMENT_TOO_SOON",
  "message": "Mỗi 7 ngày chỉ được tự đánh giá một lần.",
  "errors": {
    "nextAllowedAt": "2026-12-17T02:20:06.052774Z"
  },
  "nextAllowedAt": "2026-12-17T02:20:06.052774Z"
}
```

`GET /me/skill-comparison` — phản hồi `200 OK` của C1:

```json
[
  {
    "skill": { "id": "00000000-0000-0000-0001-000000000001", "code": "JAVA", "name": "Java" },
    "measured": 82.727273,
    "self": 98,
    "gap": 15.272727,
    "flag": "OVER"
  },
  {
    "skill": { "id": "00000000-0000-0000-0001-000000000002", "code": "SPRING_BOOT", "name": "Spring Boot" },
    "measured": 79.166667,
    "self": 75,
    "gap": -4.166667,
    "flag": "MATCH"
  },
  {
    "skill": { "id": "00000000-0000-0000-0001-000000000003", "code": "SQL", "name": "SQL" },
    "measured": 82.222222,
    "self": 81,
    "gap": -1.222222,
    "flag": "MATCH"
  },
  {
    "skill": { "id": "00000000-0000-0000-0001-000000000004", "code": "GIT", "name": "Git" },
    "measured": 90,
    "self": 60,
    "gap": -30,
    "flag": "UNDER"
  },
  {
    "skill": { "id": "00000000-0000-0000-0001-000000000018", "code": "COMMUNICATION", "name": "Giao tiếp" },
    "measured": null,
    "self": 65,
    "gap": null,
    "flag": null
  },
  {
    "skill": { "id": "00000000-0000-0000-0001-000000000019", "code": "TEAMWORK", "name": "Làm việc nhóm" },
    "measured": 90,
    "self": 90,
    "gap": 0,
    "flag": "MATCH"
  }
]
```

## 4. Quy tắc nghiệp vụ

- **Chọn khung theo vị trí mục tiêu và khung mặc định:**
  - `assessment-service` gọi `GET /me/target` của `learning-service`. Nếu mục tiêu hiện tại có `type = POSITION`, hệ thống đổi `id` vị trí sang mã `code` qua `GET /target-positions` rồi tìm mẫu phiếu đang bật (`active = true`) có `target_position_code` khớp không phân biệt hoa thường (nếu nhiều mẫu cùng khớp thì lấy mẫu có `id` nhỏ nhất) và trả `isDefault = false`.
  - Khi ứng viên chưa chọn mục tiêu (`target = null`), mục tiêu đang là `JOB` (vẫn trả `target = {type: "JOB", name}`), không có mẫu đang bật nào khớp mã vị trí, hoặc `learning-service` không phản hồi, hệ thống rơi về khung mặc định `"Phỏng vấn kỹ thuật chung"` (`a1000000-0000-0000-0000-000000000002`, `isDefault = true`).
- **Gộp kỹ năng trùng và đối chiếu danh mục:**
  - Tiêu chí (`evaluation_criteria`) của mẫu được xếp theo `sort_order` tăng dần rồi `id` tăng dần.
  - Nếu một mẫu có nhiều tiêu chí cùng `skill_code`, hệ thống gộp chúng thành một phần tử kỹ năng duy nhất ở vị trí xuất hiện đầu tiên và nối `description` bằng `"; "`.
  - Các mã kỹ năng không tồn tại hoặc có `active = false` trong danh mục `GET /skills` của `profile-service` bị loại bỏ; nếu khung không còn kỹ năng khả dụng nào thì trả `404 NOT_FOUND`.
- **Điểm nguyên 0–100 và kiểm tra tập kỹ năng:**
  - Mỗi kỹ năng nhận `score` là **số nguyên từ `0` đến `100`**; `note` là tuỳ chọn, tối đa 1000 ký tự (chuỗi rỗng hoặc chỉ chứa khoảng trắng được lưu thành `null`).
  - Tập `skillId` trong `scores` phải khớp **đúng và đủ** tập kỹ năng khả dụng của mẫu `templateId` (không thiếu, không thừa, không trùng `skillId`); sai tập kỹ năng trả `400 VALIDATION_ERROR` kèm chi tiết trong `errors.scores`. Mẫu không tồn tại trả `404 NOT_FOUND`, mẫu đã tắt (`active = false`) trả `400 BAD_REQUEST`.
- **Cửa sổ 7 ngày trượt và `nextAllowedAt`:**
  - Tần suất tự đánh giá giới hạn tối đa **1 lần trong cửa sổ trượt 7 ngày** (`submitted_at` gần nhất cộng đúng `7 × 24` giờ, không tính theo tuần lịch).
  - Khi `now < lastSubmittedAt + 7 ngày`, `GET /me/self-assessment/template` trả `nextAllowedAt = lastSubmittedAt + 7 ngày` (ngược lại trả `null`; đúng tại mốc `now == nextAllowedAt` đã được gửi lại), và `POST /me/self-assessments` từ chối với `409 SELF_ASSESSMENT_TOO_SOON` kèm `nextAllowedAt` ở cả cấp ngoài lẫn `errors.nextAllowedAt`.
  - Trước khi kiểm tra cửa sổ 7 ngày, `submit` đảm bảo tồn tại dòng `self_assessment_locks(user_id)` và giữ khoá ghi `PESSIMISTIC_WRITE`, nhờ đó hai request gửi đồng thời của cùng một ứng viên bị tuần tự hoá (chỉ một lần `201`, lần còn lại `409`).
- **Ghi `self_score` sang `profile-service` trong một giao dịch và rollback khi lỗi:**
  - Trong `@Transactional` của `assessment-service`, hệ thống `saveAndFlush` `self_assessments` và `self_assessment_scores` trước để kiểm tra sớm ràng buộc DB, rồi gọi `POST /internal/profiles/{userId}/self-scores`.
  - Ở `profile-service`, thao tác **gộp** khoá hồ sơ người dùng (`lockProfile`), giữ nguyên các kỹ năng tự khai ngoài khung đã có từ trước (ví dụ từ HS-02), ghi đè hoặc thêm mới các kỹ năng trong khung vào bằng chứng nguồn `SELF` (`verified = false`) và cột `skill_scores.self_score` trong một transaction.
  - Nếu lời gọi `profile-service` lỗi hoặc timeout, `assessment-service` trả `503 EXTERNAL_UNAVAILABLE` và rollback toàn bộ bản ghi `self_assessments` cùng `self_assessment_scores`.
- **Không đổi `verified_score` và bậc năng lực:**
  - Điểm tự đánh giá chỉ cập nhật `self_score` và bằng chứng `SELF` (`verified = false`), **không bao giờ** đi vào công thức tính `verified_score`, không làm thay đổi bậc năng lực (`level`), điểm sẵn sàng DT-01 hay độ khớp JD DN-06.
- **Công thức `gap`, ngưỡng 15 và trường hợp `measured` là `null`:**
  - `GET /me/skill-comparison` đọc `GET /profiles/me/skills` của ứng viên, giữ nguyên thứ tự nhóm rồi mã kỹ năng từ `profile-service`, và chỉ trả các kỹ năng có `selfScore != null` (gồm cả điểm từ DG-02 và HS-02; chưa có kỹ năng tự chấm nào thì trả `[]`).
  - Tính chính xác bằng `BigDecimal`, không làm tròn trước khi so sánh (tối đa 6 chữ số thập phân):
    - `gap = self − measured`.
    - Ngưỡng lệch tuyệt đối là **`15`**: `gap > 15` → `OVER`; `gap < -15` → `UNDER`; `|gap| <= 15` (kể cả đúng bằng `15` hoặc `-15`) → `MATCH`.
    - Khi chưa có điểm đo xác minh (`measured = null`) thì cả `gap` và `flag` đều là `null` (khác với `measured = 0`, khi đó vẫn tính `gap = self` và gán `flag`).

## 5. Dữ liệu mẫu

Ba ứng viên mẫu trên môi trường `dev`:

- **C1 (`lms-sv-001`)** — có mục tiêu `Java Backend Fresher`, nhận khung `a1000000-0000-0000-0000-000000000001` `"Java Backend – Thực tập"` (`isDefault = false`). Phản hồi `POST 201`: `id = 108c0bd7-9fbe-4e20-81e6-4217434c5a6f`, `submittedAt = 2026-12-10T02:20:06.052774Z`, `nextAllowedAt = 2026-12-17T02:20:06.052774Z`.
- **C2 (`lms-sv-002`)** — chưa chọn mục tiêu, nhận khung mặc định `a1000000-0000-0000-0000-000000000002` `"Phỏng vấn kỹ thuật chung"` (`isDefault = true`). Phản hồi `POST 201`: `id = 53dc72fe-3c65-4b8d-b3eb-4c8a5866b48b`, `submittedAt = 2026-12-10T02:20:06.282982300Z`, `nextAllowedAt = 2026-12-17T02:20:06.282982300Z`.
- **C3 (`lms-sv-003`)** — chưa chọn mục tiêu, nhận khung mặc định `a1000000-0000-0000-0000-000000000002` `"Phỏng vấn kỹ thuật chung"` (`isDefault = true`). Phản hồi `POST 201`: `id = e7b32c0f-7ec1-4e46-b501-fad6f8a9a391`, `submittedAt = 2026-12-10T02:20:06.543583300Z`, `nextAllowedAt = 2026-12-17T02:20:06.543583300Z`.

Kết quả `GET /me/skill-comparison` sau khi gửi điểm mẫu:

| Ứng viên | Kỹ năng | Tự chấm | Điểm đo | Gap | Flag | Template | `nextAllowedAt` |
| --- | --- | --- | --- | --- | --- | --- | --- |
| C1 | `JAVA` | 98 | 82.727273 | 15.272727 | `OVER` | `a1000000-0000-0000-0000-000000000001` | `2026-12-17T02:20:06.052774Z` |
| C1 | `SPRING_BOOT` | 75 | 79.166667 | -4.166667 | `MATCH` | `a1000000-0000-0000-0000-000000000001` | `2026-12-17T02:20:06.052774Z` |
| C1 | `SQL` | 81 | 82.222222 | -1.222222 | `MATCH` | `a1000000-0000-0000-0000-000000000001` | `2026-12-17T02:20:06.052774Z` |
| C1 | `GIT` | 60 | 90 | -30 | `UNDER` | `a1000000-0000-0000-0000-000000000001` | `2026-12-17T02:20:06.052774Z` |
| C1 | `COMMUNICATION` | 65 | `null` | `null` | `null` | (tự khai cũ HS-02, không thuộc khung) | `2026-12-17T02:20:06.052774Z` |
| C1 | `TEAMWORK` | 90 | 90 | 0 | `MATCH` | `a1000000-0000-0000-0000-000000000001` | `2026-12-17T02:20:06.052774Z` |
| C2 | `SQL` | 40 | 65 | -25 | `UNDER` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.282982Z` |
| C2 | `DSA` | 55 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.282982Z` |
| C2 | `OOP` | 70 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.282982Z` |
| C2 | `COMMUNICATION` | 60 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.282982Z` |
| C2 | `TEAMWORK` | 98 | 80 | 18 | `OVER` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.282982Z` |
| C3 | `SQL` | 65 | 58.846154 | 6.153846 | `MATCH` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.543583Z` |
| C3 | `DSA` | 50 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.543583Z` |
| C3 | `OOP` | 60 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.543583Z` |
| C3 | `COMMUNICATION` | 60 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.543583Z` |
| C3 | `TEAMWORK` | 70 | `null` | `null` | `null` | `a1000000-0000-0000-0000-000000000002` | `2026-12-17T02:20:06.543583Z` |

Ba tình huống nghiệm thu trên dữ liệu mẫu:

- **`OVER` (`gap > 15`):** C1 ở `JAVA` (`gap = 15.272727`), C2 ở `TEAMWORK` (`gap = 18`).
- **`UNDER` (`gap < -15`):** C1 ở `GIT` (`gap = -30`), C2 ở `SQL` (`gap = -25`).
- **Chưa có điểm đo (`measured = null`, `gap = null`, `flag = null`):** C2 (`DSA`, `OOP`, `COMMUNICATION`), C3 (`DSA`, `OOP`, `COMMUNICATION`, `TEAMWORK`) và C1 (`COMMUNICATION` từ tự khai HS-02 được giữ nguyên sau khi gộp). Riêng C2 thể hiện đủ cả ba tình huống trên một tài khoản.

> Lưu ý điểm đo live: trên stack dev đang chạy, điểm xác minh của C1 (`JAVA = 82.727273`, `SPRING_BOOT = 79.166667`, `SQL = 82.222222`) khác số baseline tĩnh ở [DT-01-gap-analysis.md](DT-01-gap-analysis.md) mục 5 do `profile-service` đồng bộ thêm bằng chứng thực tập (`INTERNSHIP`).

### Cách tạo lại dữ liệu mẫu

1. Xoá lịch sử tự đánh giá và khoá 7 ngày của riêng ba tài khoản mẫu (`lms-sv-001`, `lms-sv-002`, `lms-sv-003`) bằng [dg02-demo-reset.sql](fixtures/dg02-demo-reset.sql) (điểm tự khai ở `profile-service` sẽ được ghi đè khi gửi lại):

   ```bash
   docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs < docs/api/fixtures/dg02-demo-reset.sql
   ```

2. Chạy tuần tự các mục 1 → 5 trong [DG-02.http](DG-02.http) bằng IntelliJ HTTP Client hoặc VS Code REST Client để lấy JWT qua vé SSO dev, đặt vị trí mục tiêu `Java Backend Fresher` cho C1, lấy khung, gửi bản tự đánh giá cho C1/C2/C3, xem kết quả so sánh và xác nhận lần gửi lại ngay trả `409 SELF_ASSESSMENT_TOO_SOON`.

## 6. Giao diện

Ứng viên truy cập qua hai mục menu **"Tự đánh giá"** (`/candidate/self-assessment`) và **"So sánh năng lực"** (`/candidate/skill-comparison`) trên thanh điều hướng (nhóm "Phát triển" trên header ứng viên), hoặc từ liên kết **"Tự đánh giá kỹ năng"** ở đầu trang `/candidate/profile`.

- **Màn Tự đánh giá (`/candidate/self-assessment`):**
  - Hiện tên khung đánh giá cùng dòng `"Khung theo mục tiêu: <tên vị trí>"` hoặc `"Bạn chưa có mục tiêu nghề nghiệp nên dùng khung mặc định."` kèm liên kết **"Chọn mục tiêu"** sang `/candidate/gap-analysis`.
  - Mỗi kỹ năng gồm tên, mô tả tiêu chí, huy hiệu điểm (`"<điểm>/100"` hoặc `"Chưa chấm"`), thanh trượt `0–100` đồng bộ hai chiều với ô nhập số nguyên, và ô `"Ghi chú (không bắt buộc)"` có bộ đếm `0/1000`. Nút gửi là **"Gửi tự đánh giá"** (khoá chống bấm đúp khi đang gửi).
  - Gửi thành công hiện thông báo **"Đã lưu tự đánh giá"** kèm thời điểm mở khoá và nút **"Xem so sánh với kết quả đo"**.
  - Khi đang trong cửa sổ khoá 7 ngày (`nextAllowedAt` từ `GET /me/self-assessment/template` hoặc từ `errors.nextAllowedAt` của lỗi `409`), form được ẩn hoàn toàn và thay bằng hộp cảnh báo **"Bạn đã tự đánh giá gần đây"** (`"Mỗi ứng viên chỉ gửi một lần trong 7 ngày. Bạn có thể gửi lại từ <ngày giờ>."`) kèm nút **"Xem so sánh với kết quả đo"**.
- **Màn So sánh năng lực (`/candidate/skill-comparison`):**
  - Đầu danh sách có chú giải `"Thanh là điểm đo đã xác minh, vạch đứng là điểm bạn tự đánh giá."` và liên kết **"Tự đánh giá lại"**.
  - Mỗi kỹ năng có điểm đo (`measured != null`, kể cả `0`) hiển thị `"Tự đánh giá: <self>"`, `"Điểm đo: <measured>"`, `"Lệch: +<gap>"` / `"Lệch: −<|gap|>"` (dấu trừ Unicode `U+2212`) / `"Lệch: 0"`, thanh ngang rộng `width: <measured>%` trên thang `0..100` và vạch đứng tại `left: <self>%`.
  - Nhãn độ lệch chỉ hiển thị khi `|gap| > 15`: **`"Tự đánh giá cao hơn thực tế"`** (`OVER`, cảnh báo vàng) hoặc **`"Tự đánh giá thấp hơn thực tế"`** (`UNDER`, thông tin xanh); khi `MATCH` (`|gap| <= 15`) không hiển thị nhãn lệch.
  - Khi kỹ năng chưa có điểm đo (`measured == null`): **không vẽ thanh và vạch**, chỉ hiện `"Tự đánh giá: <self>"` cùng ghi chú **`"Chưa có dữ liệu đo"`**.
  - Khi chưa có kỹ năng tự chấm nào (`[]`), màn hình hiện `"Bạn chưa tự đánh giá kỹ năng nào nên chưa có gì để so sánh."` kèm nút **"Tự đánh giá ngay"**. Lỗi `503` ở cả hai màn đều hiện thông báo lỗi kèm nút **"Thử lại"**.

Ảnh chụp màn hình thực tế (desktop rộng 1280 px, tài khoản mẫu C2 Trần Thị Bình):

![Màn tự đánh giá ở trạng thái khoá 7 ngày](screenshots/DG-02/01-man-tu-danh-gia.png)

![Màn so sánh tự đánh giá với kết quả đo của C2](screenshots/DG-02/02-man-so-sanh.png)

## 7. Cách chạy

Cần Docker (Postgres, Redis, RabbitMQ, MailHog), JDK 21 + Maven 3.9+, Node 24. Không cần chạy `company-service` vì khung tự đánh giá chỉ tra vị trí mục tiêu qua `learning-service`. Chạy từ gốc repo, mỗi tiến trình dài ở một terminal riêng:

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres redis rabbitmq mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/learning-service,services/assessment-service,api-gateway -am install -DskipTests
```

Khởi chạy các service và frontend (trên PowerShell dùng `$env:INTERNAL_SERVICE_KEY="dev-internal-key"` và đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy; không dùng `-am spring-boot:run`):

```bash
export INTERNAL_SERVICE_KEY=dev-internal-key
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"        # :8081, tài khoản mẫu & /auth/dev/sso-ticket (chạy trước)
PROFILE_DEMO_DATA_ENABLED=true mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8082, điểm kỹ năng mẫu
mvn -f server/services/learning-service/pom.xml spring-boot:run                                         # :8084
mvn -f server/services/assessment-service/pom.xml spring-boot:run                                       # :8087
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/candidate/self-assessment
```

Lưu ý cấu hình và kiểm tra:

- **Biến môi trường của `assessment-service` và `learning-service`:** trong `application.yml` đã đặt sẵn giá trị mặc định khớp môi trường local (`INTERNAL_SERVICE_KEY=dev-internal-key`, `PROFILE_SERVICE_URL=http://localhost:8082`, `LEARNING_SERVICE_URL=http://localhost:8084`; khi chạy qua `infra/compose.yaml` thì `LEARNING_SERVICE_URL` là `http://learning-service:8084`). Nếu đổi `INTERNAL_SERVICE_KEY` thì phải đặt cùng giá trị cho cả `profile-service`, `learning-service` và `assessment-service`; khoá rỗng hoặc lệch nhau sẽ làm `POST /me/self-assessments` trả `503 EXTERNAL_UNAVAILABLE`.
- `identity-service` phải chạy profile `dev` để có tài khoản mẫu và endpoint cấp vé SSO dev; `profile-service` phải chạy profile `dev` kèm `PROFILE_DEMO_DATA_ENABLED=true` để có điểm kỹ năng mẫu. Đợi `/actuator/health` báo `UP` trên từng cổng (xem [service-conventions.md](../architecture/service-conventions.md)).
- Kiểm tra tự động backend:

  ```bash
  mvn -f server/pom.xml clean test
  mvn -f server/pom.xml -pl services/profile-service,services/assessment-service,api-gateway -am test
  ```

- Kiểm tra tự động frontend và Playwright (chạy trong `web/`, e2e dùng API giả nên không cần bật backend):

  ```bash
  npm run type-check
  npm run lint
  npm run build
  npx playwright test e2e/dg02-self-assessment.spec.ts e2e/dg02-skill-comparison.spec.ts e2e/candidate-topbar.spec.ts e2e/hs02-profile.spec.ts
  ```

## 8. Lưu ý và hạn chế đã biết

- **Cập nhật điểm sang `profile-service` không nguyên tử giữa hai service:** `assessment-service` thực hiện `saveAndFlush` bản ghi tự đánh giá rồi gọi đồng bộ `POST /internal/profiles/{userId}/self-scores` qua HTTP trước khi commit transaction cục bộ. Nếu `profile-service` lỗi thì `assessment-service` rollback sạch; tuy nhiên hai DB không dùng giao dịch phân tán: trong tình huống hiếm khi `profile-service` đã commit xong nhưng bước commit cuối ở `assessment-service` gặp sự cố hạ tầng, `profile-service` sẽ lưu `self_score` mới mà `assessment-service` chưa lưu lần gửi (ứng viên không bị khoá 7 ngày và lần gửi lại sẽ ghi đè điểm ở `profile-service`).
- **Khoá theo người dùng giữ tối đa ~15 giây khi `profile-service` chậm:** lời gọi HTTP sang `profile-service` diễn ra trong khi transaction của `assessment-service` đang giữ khoá dòng `SELECT ... FOR UPDATE` trên `self_assessment_locks(user_id)`. Thời gian giữ khoá bị chặn trên bởi `connectTimeout = 5s` cộng `readTimeout = 10s` (tối đa khoảng **15 giây**) của `HttpProfileSkillClient`, không treo vô hạn và chỉ chặn các request gửi trùng của cùng ứng viên đó.
- **Mẫu mặc định gắn cứng theo UUID:** `SelfAssessmentTemplateServiceImpl` trỏ cứng hằng `DEFAULT_TEMPLATE_ID = a1000000-0000-0000-0000-000000000002` (`"Phỏng vấn kỹ thuật chung"`). Nếu quản trị viên tắt (`active = false`) mẫu này ở màn quản trị NT-12 thì ứng viên chưa có mục tiêu khớp vị trí sẽ nhận `404 NOT_FOUND` khi mở màn tự đánh giá.
- **Mentor thấy thêm các mẫu phiếu theo vị trí ở `GET /evaluation-templates`:** ba mẫu seed mới ở `V5` (`Frontend ReactJS – Thực tập`, `Tester – Thực tập`, `Fullstack – Thực tập`) lưu chung bảng `evaluation_templates` với `context = INTERNSHIP` và `active = true`, nên `GET /evaluation-templates` trả tổng cộng 5 mẫu đang bật (4 mẫu `INTERNSHIP`, 1 mẫu `INTERVIEW`) kèm trường `targetPositionCode`. Đồng thời, cờ `inUse` ở `/admin/evaluation-templates` đã tính cả `self_assessments` để không cho xoá hoặc sửa tiêu chí của mẫu đã có ứng viên tự đánh giá.

## 9. Ca kiểm thử và tiêu chí nghiệm thu

Các lớp kiểm thử tự động trong repo:

- **`assessment-service`** (`server/services/assessment-service/src/test/java/com/rikkei/jobs/assessment/`): `SelfAssessmentSchemaTest`, `PositionTemplateSeedTest`, `SelfAssessmentTemplateApiTest`, `SelfAssessmentSubmitApiTest`, `SubmitSelfAssessmentRequestValidationTest`, `SelfAssessmentResponseJsonTest`, `SkillComparisonApiTest`, `SkillComparisonSecurityApiTest`, `SkillComparisonItemJsonTest`, `util/SkillComparisonCalculatorTest`, `client/HttpLearningClientTest`, `client/HttpProfileSkillClientTest`, cùng các test hồi quy mẫu phiếu `EvaluationTemplateApiTest`, `EvaluationSchemaTest`, `AdminTemplateApiTest`.
- **`profile-service`** (`server/services/profile-service/src/test/java/com/rikkei/jobs/profile/`): `InternalSelfScoresApiTest`, `InternalSelfScoresAuthApiTest`, `InternalSelfScoresBlankKeyApiTest`, `service/MergeSelfSkillsServiceTest` và hồi quy `SelfSkillsApiTest`.
- **`api-gateway`** (`server/api-gateway/src/test/java/com/rikkei/jobs/gateway/`): `AssessmentRouteIntegrationTest`.
- **Frontend e2e** (`web/e2e/`): `dg02-self-assessment.spec.ts`, `dg02-skill-comparison.spec.ts`, `candidate-topbar.spec.ts`, `hs02-profile.spec.ts`.

| # | Ca kiểm thử / nghiệm thu | Tiêu chí đạt | Lớp / file kiểm thử tương ứng |
| --- | --- | --- | --- |
| 1 | Gửi lần hai trong vòng 7 ngày | `POST /me/self-assessments` trả `409 SELF_ASSESSMENT_TOO_SOON` kèm `nextAllowedAt` ở cả cấp ngoài và `errors.nextAllowedAt`; đúng mốc đủ 7 ngày gửi lại thành công `201`; hai request song song chỉ một request `201`, request kia `409`; giao diện ẩn form và hiện hộp cảnh báo khoá 7 ngày | `SelfAssessmentSubmitApiTest`, `SelfAssessmentResponseJsonTest`, `dg02-self-assessment.spec.ts` |
| 2 | Vị trí vạch tự đánh giá và thanh điểm đo | Thanh điểm đo có `style.width = <measured>%`, vạch dọc tự đánh giá đặt đúng `style.left = <self>%` trên thang `0..100` (gồm cả biên `0%`, `100%` và số thập phân); không tràn ngang ở màn hình 390 px | `dg02-skill-comparison.spec.ts` |
| 3 | Độ lệch `> 15` hiện nhãn đúng chiều | `gap = self - measured` tính bằng `BigDecimal` không làm tròn; `gap > 15` → `OVER` (`"Tự đánh giá cao hơn thực tế"`), `gap < -15` → `UNDER` (`"Tự đánh giá thấp hơn thực tế"`), đúng biên `15` hoặc `-15` và `|gap| <= 15` → `MATCH` (ẩn nhãn lệch) | `SkillComparisonCalculatorTest`, `SkillComparisonApiTest`, `dg02-skill-comparison.spec.ts` |
| 4 | Kỹ năng chưa có điểm đo (`measured = null`) | API trả `measured: null, gap: null, flag: null`; giao diện **không vẽ thanh và vạch**, chỉ hiện điểm tự đánh giá và ghi chú `"Chưa có dữ liệu đo"` (khác với `measured = 0` vẫn vẽ thanh và vạch) | `SkillComparisonCalculatorTest`, `SkillComparisonApiTest`, `SkillComparisonItemJsonTest`, `dg02-skill-comparison.spec.ts` |
| 5 | Chọn khung theo mục tiêu và rơi về mặc định | Có mục tiêu `POSITION` khớp `target_position_code` → trả mẫu vị trí (`isDefault = false`); chưa chọn mục tiêu, mục tiêu là `JOB`, hoặc `learning-service` lỗi/timeout → rơi về mẫu mặc định `...0002` (`isDefault = true`, không trả 503); gộp tiêu chí trùng `skill_code` | `SelfAssessmentTemplateApiTest`, `HttpLearningClientTest`, `PositionTemplateSeedTest`, `dg02-self-assessment.spec.ts` |
| 6 | Ràng buộc điểm, tập kỹ năng và rollback khi `profile-service` lỗi | Điểm ngoài `0..100` hoặc không nguyên, `note` > 1000 ký tự, thiếu/thừa/trùng `skillId` → `400 VALIDATION_ERROR`; `profile-service` lỗi/timeout → `503 EXTERNAL_UNAVAILABLE` và không còn dòng nào trong `self_assessments` / `self_assessment_scores` | `SubmitSelfAssessmentRequestValidationTest`, `SelfAssessmentSubmitApiTest`, `SelfAssessmentSchemaTest`, `HttpProfileSkillClientTest`, `dg02-self-assessment.spec.ts` |
| 7 | Ghi gộp `self_score` nội bộ và bảo toàn `verified_score` | `POST /internal/profiles/{userId}/self-scores` yêu cầu cả JWT `CANDIDATE` (`sub == userId`) và `X-Internal-Key` (khoá rỗng từ chối tất cả `401`); giữ nguyên kỹ năng tự khai ngoài khung, không làm đổi `verified_score` hay `level`; gateway định tuyến đúng 3 đường dẫn `/api/v1/me/...` và không mở `/internal/**` | `InternalSelfScoresApiTest`, `InternalSelfScoresAuthApiTest`, `InternalSelfScoresBlankKeyApiTest`, `MergeSelfSkillsServiceTest`, `SkillComparisonSecurityApiTest`, `AssessmentRouteIntegrationTest` |

## 10. Trạng thái xác minh

| Hạng mục | Kết quả | Ghi chú |
| --- | --- | --- |
| Chạy thật `DG-02.http` và `dg02-demo-reset.sql` (ba ứng viên mẫu, ca 409) | Đạt (2026-12-10) | Đã chạy với ba ứng viên mẫu và ca 409 (đã tự đánh giá trong 7 ngày). |
| `mvn -f server/pom.xml clean test` | Đạt (1.833 test, 0 lỗi, 1 bỏ qua, 2026-12-10) | common-core 14, api-gateway 54, identity 278, profile 263 (1 bỏ qua), company 471, internship 5, assessment 198, learning 151, recruitment 320, ai 79. Chạy với `TESTCONTAINERS_RYUK_DISABLED=true`, recruitment trỏ DB `rikkei_jobs_test` và pool 2. Lưu ý: không đặt pool 2 cho assessment-service vì `concurrentFirstSubmitsLetExactlyOneThrough` cần nhiều hơn 2 kết nối (nếu đặt sẽ hết kết nối, đỏ giả); nên chạy assessment/learning/ai và recruitment thành hai lượt. |
| `npm run type-check`, `npm run lint`, `npm run build` | Đạt (2026-12-10) | type-check và build thành công; lint 0 lỗi, 1 cảnh báo cũ ở `commitlint.config.mjs` (không thuộc DG-02). |
| Playwright e2e (`dg02-self-assessment`, `dg02-skill-comparison`, `candidate-topbar`, `hs02-profile`) | Đạt (28/28 test, 2026-12-10) | Chromium, dev server tự khởi động. |
| Ảnh màn hình `docs/api/screenshots/DG-02/` | Đạt | Hai ảnh PNG đã có và đã commit. |

## 11. Checklist nộp PR

- [ ] Nhánh `feature/DG-02-self-assessment`, PR **vào `test`** (không vào `main`), tiêu đề `[DG-02] Ứng viên tự đánh giá và so sánh với kết quả đo`
- [ ] Có đủ: cách chạy, dữ liệu mẫu ba ứng viên và cách tạo lại ([DG-02.http](DG-02.http), [dg02-demo-reset.sql](fixtures/dg02-demo-reset.sql)), ảnh màn hình ([01-man-tu-danh-gia.png](screenshots/DG-02/01-man-tu-danh-gia.png), [02-man-so-sanh.png](screenshots/DG-02/02-man-so-sanh.png)), OpenAPI ([dg02-openapi.yaml](dg02-openapi.yaml)), migration `V4__self_assessments.sql` và `V5__seed_position_templates.sql`
- [ ] Đạt tiêu chí nghiệm thu: gửi lần hai trong 7 ngày trả `409 SELF_ASSESSMENT_TOO_SOON`; vạch tự đánh giá đặt đúng vị trí phần trăm; lệch `> 15` hiện nhãn đúng chiều (đúng `15` là `MATCH`); kỹ năng chưa có điểm đo không vẽ thanh và hiện `"Chưa có dữ liệu đo"`; không làm đổi `verified_score` hay bậc năng lực
- [ ] Chạy thật toàn luồng `DG-02.http`, chạy toàn bộ kiểm thử tự động và điền kết quả vào mục 10
- [ ] Tự chạy `npm run lint` và `npm run build` ở `web/` (CI chỉ chạy `type-check`)
- [ ] Một bạn trong nhóm review trước, mentor duyệt PR
