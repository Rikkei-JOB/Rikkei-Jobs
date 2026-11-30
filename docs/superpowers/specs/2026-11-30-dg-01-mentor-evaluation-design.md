# DG-01 — Phiếu đánh giá của mentor theo khung kỹ năng (Thiết kế)

- **Ngày:** 2026-11-30
- **Task:** DG-01 (Đánh giá năng lực)
- **Phụ thuộc:** HS-01 (profile-service: `skill_evidences`, `recomputeSkills`)
- **Ngoài phạm vi (task khác):** màn nhập phiếu của mentor (DG-04), lối vào từ lms-pm (TT-04)
- **Nhánh/PR:** nhánh `feature/DG-01-mentor-evaluation` từ `test`, PR **vào `test`** (quy ước nhóm; đề bài ghi "develop" nhưng nhóm dùng `test`)

---

## 1. Mục tiêu và lý do

Mentor chấm ứng viên theo một **phiếu đánh giá** (template) gồm nhiều **tiêu chí**, mỗi tiêu chí gắn với một **kỹ năng** trong danh mục HS-01 và có **trọng số**. Phiếu ở trạng thái `DRAFT` còn sửa được; khi **submit** thì khoá lại và trở thành **bằng chứng đã xác thực**: mỗi tiêu chí sinh một `skill_evidence` nguồn `MENTOR`, `verified=true`, điểm bằng điểm tiêu chí; sau đó gọi `recomputeSkills` để cập nhật chỉ số kỹ năng của ứng viên.

Lý do: hiện HS-01 chỉ sinh bằng chứng tự động từ hệ thống ngoài (LMS/EXAM/PM) và điểm tự khai (SELF). Chưa có con đường nào để **đánh giá có chủ đích của con người** (mentor) đi vào hồ sơ kỹ năng. DG-01 bổ sung con đường đó và biến phiếu đã gửi thành bằng chứng tin cậy nhất (MENTOR, verified).

---

## 2. Goals / Non-goals / Anti-goals

**Goals**
- DB + BE + FE đủ cho: quản lý template/tiêu chí (seed sẵn), tạo/sửa/submit phiếu, xem phiếu trong hồ sơ ứng viên.
- Submit sinh bằng chứng `MENTOR verified=true` và kích hoạt recompute của HS-01; chỉ số kỹ năng đổi ngay.
- Tôn trọng ranh giới service: assessment-service sở hữu nghiệp vụ phiếu; profile-service sở hữu bằng chứng/chỉ số.

**Non-goals (để task khác / lần sau)**
- Màn nhập phiếu cho mentor (DG-04) — FE lần này chỉ là khối **đọc** trong hồ sơ ứng viên.
- Lối vào tạo phiếu từ lms-pm (TT-04).
- Liên kết thực tế tới `batch_id` (TT) và `interview_round_id` (UT): cột có sẵn, nhận giá trị nếu client gửi, không validate tồn tại ở DG-01.
- CRUD template qua API cho admin (template là dữ liệu seed; tạo động để sau).

**Anti-goals (coi là thất bại dù chạy được)**
- Phiếu đã `SUBMITTED` mà vẫn sửa được nội dung/điểm.
- Mentor này sửa/đọc được phiếu nháp của mentor khác.
- Submit để lại trạng thái lệch: phiếu `SUBMITTED` nhưng không có bằng chứng, hoặc có bằng chứng mà phiếu vẫn `DRAFT` và không bao giờ được dọn.
- Nhân đôi bằng chứng khi submit lại / retry.
- assessment-service đọc thẳng bảng của profile-service, hoặc profile-service hiểu khái niệm "evaluation".

---

## 3. Ràng buộc

- **Kiến trúc:** request qua gateway `/api/v1/<khu>/**` → service, `StripPrefix=2`. Trả thẳng DTO camelCase, thời gian ISO-8601 có múi giờ. Lỗi dùng `ErrorResponse {code, message, errors?}` của common-core.
- **HS-01 đã merge:** sửa được **code** profile-service, **không** đụng nhánh cũ của HS-01. `EvidenceSource.MENTOR` và `skill_evidences.external_record_id` nullable đã có sẵn → **không cần đổi schema profile-service**. `recomputeFromEvidences` đã tính đúng bằng chứng MENTOR verified (vì `verified=true && source!=SELF`).
- **assessment-service hiện trống** (chỉ có ping). Đây là entity/migration/Flyway **đầu tiên** của service này → phải thêm `flyway-core` + `flyway-database-postgresql` vào pom và đặt schema riêng `assessment` (mẫu: company-service), SQL migration chạy được cả PostgreSQL lẫn H2 `MODE=PostgreSQL`.
- **Tham chiếu chéo service chỉ bằng ID/mã**, không FK chéo schema. `evaluation_criteria` tham chiếu kỹ năng của profile-service bằng **`skill_code`** (xem §4, quyết định D1).
- **Khoá nội bộ:** gọi profile-service dùng mẫu DN-06 — gửi `X-Internal-Key` **và** chuyển tiếp `Authorization` của mentor; endpoint `@PreAuthorize` + so khoá bằng `MessageDigest.isEqual`, khoá rỗng từ chối tất cả.
- **Không gọi HTTP trong transaction đang mở**, trừ ngoại lệ "hai bên phải đổi cùng nhau" (mẫu DN-07) — áp dụng cho submit (xem §7).

---

## 4. Các phương án đã cân nhắc

**A. Gộp tất cả vào profile-service.** Template/phiếu là bảng mới trong profile-service; submit gọi thẳng `recomputeSkills` cùng tiến trình.
- *Được:* giao dịch nguyên tử, không cần API chéo.
- *Mất:* phình service của người khác bằng một domain (quy trình chấm điểm) không thuộc về nó; lệch phân công "assessment"; khó cho DG-04/TT-04 về sau.

**B. (CHỌN) assessment-service sở hữu nghiệp vụ phiếu; profile-service thêm một endpoint nội bộ ghi bằng chứng MENTOR + recompute.**
- *Được:* đúng phân công (DG = assessment, 8087), đúng ranh giới dữ liệu, tái dùng mẫu internal-call đã kiểm chứng (DN-06/DN-07), mở đường tự nhiên cho DG-04/TT-04.
- *Mất:* phải quản lý nhất quán chéo service ở lúc submit (giải quyết bằng mẫu DN-07, §7).

**C. Chéo service bằng sự kiện (RabbitMQ outbox).**
- *Được:* tách rời hoàn toàn, chịu lỗi tốt.
- *Mất:* recompute trở thành **eventual** → tiêu chí nghiệm thu "submit xong → chỉ số đổi" sẽ chạy đua/nhấp nháy; thừa hạ tầng cho nhu cầu đồng bộ tức thời. **Loại.**

**Quyết định kèm theo:**

- **D1 — `evaluation_criteria` lưu `skill_code`, không lưu `skill_id`.** `skill_id` là UUID do profile-service sinh; assessment không FK-validate được và sẽ phải gọi profile mới seed được. 20 `skill_code` là hằng số của nhóm (docs/conventions.md) → seed tất định. assessment gửi `skill_code` sang profile; **profile tự resolve `code → skillId`** (nó sở hữu danh mục). Lệch nhẹ so với chữ "skill_id" trong đề, đổi lấy ranh giới service đúng. *(Người dùng đã đồng ý.)*
- **D2 — `GET /profiles/{userId}/evaluations` do assessment-service phục vụ.** Nó giữ dữ liệu phiếu; luật "HR xem khi hồ sơ PUBLIC" lấy bằng **một internal call** tái dùng `GET /internal/profiles/public-candidates?userIds={userId}` của profile-service (đã tồn tại) — nằm trong tập trả về nghĩa là PUBLIC. Thêm route gateway cho path này, đặt **trước** route `/profiles/**` của profile. *(Người dùng đã đồng ý.)*

---

## 5. Mô hình dữ liệu (assessment-service, schema `assessment`, Flyway `V1`)

Kiểu/ràng buộc đẩy vào schema; dùng cú pháp chạy được cả PostgreSQL và H2 `MODE=PostgreSQL`.

```
evaluation_templates
  id             uuid  PK
  name           varchar  NOT NULL
  position       varchar  NULL            -- vị trí/ngành áp dụng, dùng để lọc
  context        varchar(20) NOT NULL     -- INTERNSHIP | INTERVIEW (CHECK)
  active         boolean NOT NULL DEFAULT true

evaluation_criteria
  id             uuid  PK
  template_id    uuid  NOT NULL  FK -> evaluation_templates(id)
  skill_code     varchar NOT NULL         -- mã kỹ năng HS-01 (JAVA, SPRING, ...); không FK chéo service
  description    varchar NOT NULL
  weight         numeric(20,12) NOT NULL CHECK (weight > 0)
  -- ràng buộc: không lặp (template_id, skill_code)? -> KHÔNG. Cho phép nhiều tiêu chí cùng skill.
  INDEX (template_id)

evaluations
  id                  uuid PK
  template_id         uuid NOT NULL  FK -> evaluation_templates(id)
  user_id             uuid NOT NULL           -- ứng viên (users.id của identity)
  mentor_id           uuid NOT NULL           -- người tạo phiếu (users.id)
  context             varchar(20) NOT NULL CHECK (INTERNSHIP|INTERVIEW)
  batch_id            uuid NULL               -- TT, chưa validate ở DG-01
  interview_round_id  uuid NULL               -- UT, chưa validate ở DG-01
  status              varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (DRAFT|SUBMITTED)
  overall_comment     text NULL
  submitted_at        timestamptz NULL
  created_at          timestamptz NOT NULL
  updated_at          timestamptz NOT NULL
  INDEX (user_id), INDEX (mentor_id)

evaluation_scores
  evaluation_id  uuid NOT NULL  FK -> evaluations(id) ON DELETE CASCADE
  criterion_id   uuid NOT NULL  FK -> evaluation_criteria(id)
  score          integer NOT NULL CHECK (score BETWEEN 0 AND 100)
  comment        text NULL
  PRIMARY KEY (evaluation_id, criterion_id)
```

Ghi chú:
- `evaluation_scores` là bảng con của một phiếu: `PUT` thay thế toàn bộ tập điểm của phiếu đó (xem §6).
- `context` của phiếu nên khớp `context` của template; validate ở service (BadRequest nếu lệch).
- `numeric(20,12)` cho `weight` khớp kiểu `weight` của `skill_evidences` HS-01.

### Seed (Flyway `V2` hoặc seeder dev)

Hai template mẫu — seed **tất định** vì dùng `skill_code`:

1. **"Java Backend – Thực tập"**, `context=INTERNSHIP`, tiêu chí: `JAVA`, `SPRING` (Spring Boot), `SQL`, `GIT`, `TEAMWORK` (Làm việc nhóm) — trọng số gợi ý 1.0 mỗi tiêu chí (chốt khi plan, đối chiếu 20 mã trong docs/conventions.md).
2. **"Phỏng vấn kỹ thuật chung"**, `context=INTERVIEW`, tiêu chí: tập kỹ năng phỏng vấn chung (chốt mã khi plan).

> **Việc builder cần làm:** đối chiếu tên 5 kỹ năng với đúng `skill_code` trong `docs/conventions.md` (20 mã) trước khi viết seed; nếu một kỹ năng trong đề không có mã tương ứng, báo lại thay vì bịa mã.

---

## 6. API (assessment-service, controller map ở `/<area>` sau khi gateway bỏ `/api/v1`)

Tất cả cần JWT. Lỗi theo bảng common-core. Role: phiếu do **MENTOR** thao tác.

| Method | Đường dẫn (sau gateway) | Role | Hành vi |
| --- | --- | --- | --- |
| GET | `/evaluation-templates?position=&context=` | MENTOR (+ADMIN) | Danh sách template `active=true`, lọc theo `position`/`context` nếu truyền; kèm tiêu chí. |
| POST | `/evaluations` | MENTOR | Tạo phiếu `DRAFT`. Body: `templateId, userId, context, batchId?, interviewRoundId?, overallComment?, scores?[{criterionId, score, comment?}]`. `mentor_id` lấy từ JWT. |
| PUT | `/evaluations/{id}` | MENTOR | Sửa phiếu **chỉ khi `DRAFT`** và **chỉ mentor tạo phiếu**. Thay toàn bộ `scores` + `overallComment`. |
| POST | `/evaluations/{id}/submit` | MENTOR | Chuyển `DRAFT → SUBMITTED` (xem §7). |
| GET | `/evaluations/{id}` | MENTOR tạo phiếu (+STAFF/ADMIN) | Xem chi tiết (tiện cho DG-04 sau, và để test). |
| GET | `/profiles/{userId}/evaluations` | CANDIDATE (chính chủ) / HR (khi PUBLIC) / STAFF/ADMIN | Danh sách phiếu **đã `SUBMITTED`** của ứng viên: `{mentorId, mentorName?, context, submittedAt, templateName, scores[{skillCode, skillName?, description, score, weight, comment}], overallComment}`. |

**Phân quyền dữ liệu (ở tầng service, trả 404 khi không có quyền — theo quy ước chống dò id):**
- `PUT`/`submit`/`GET /evaluations/{id}`: `evaluation.mentor_id == principal.userId` (trừ STAFF/ADMIN cho GET). Mentor khác → **404**.
- `GET /profiles/{userId}/evaluations`:
  - `principal.userId == userId` (chính chủ, role CANDIDATE) → xem.
  - role HR → chỉ khi `userId` PUBLIC (internal check D2); không PUBLIC → **404**.
  - STAFF/ADMIN → xem.
- `GET /evaluation-templates`: chỉ cần role MENTOR/ADMIN, không gắn dữ liệu.

**Mã lỗi (ánh xạ tiêu chí nghiệm thu):**

| Tình huống | HTTP / code |
| --- | --- |
| Submit mà thiếu điểm ≥1 tiêu chí của template | **400** `VALIDATION_ERROR` (errors: criterionId → "Thiếu điểm") |
| Sửa/submit phiếu đã `SUBMITTED` | **409** `CONFLICT` (`ConflictException`) |
| Mentor khác thao tác phiếu của mentor1 | **404** `NOT_FOUND` |
| profile-service không ghi được bằng chứng khi submit | **503** (code riêng assessment, xem dưới), phiếu giữ `DRAFT` |
| Thiếu/sai JWT | 401; sai role | 403 |

> assessment-service thêm enum lỗi riêng + `@RestControllerAdvice` cho mã `EXTERNAL_UNAVAILABLE` → **503** (giống company-service) khi profile-service lỗi lúc submit.

---

## 7. Luồng submit và nhất quán chéo service (mẫu DN-07)

Submit phải đổi **hai** nơi cùng nhau: đánh dấu phiếu `SUBMITTED` (assessment) và ghi bằng chứng MENTOR + recompute (profile). Áp dụng ngoại lệ "gọi internal trước khi commit" của DN-07.

`POST /evaluations/{id}/submit` (assessment, `@Transactional`):

1. `SELECT ... FOR UPDATE` dòng phiếu.
2. Kiểm: phiếu tồn tại và `mentor_id == principal.userId` (sai → **404**); `status == DRAFT` (đã SUBMITTED → **409**).
3. Nạp tiêu chí của template; mọi tiêu chí phải có điểm trong `evaluation_scores` (thiếu → **400**).
4. Đặt `status=SUBMITTED`, `submitted_at=now`, `updated_at=now`; `save` + `flush`.
5. **Trước khi commit**, gọi profile-service:
   `POST /internal/profiles/{userId}/mentor-skills`
   body `{ evaluationRef: "eval:{id}", records: [ {skillCode, score, weight, title, recordedAt, sourceRef} ... ] }`
   - mỗi record = một tiêu chí: `skillCode` từ `evaluation_criteria.skill_code`, `score` = điểm tiêu chí (0–100), `weight` = `criteria.weight`, `recordedAt` = `submitted_at`, `sourceRef = "eval:{id}:crit:{criterionId}"`, `title = "{template.name} ({context})"`.
   - gửi `X-Internal-Key` + chuyển tiếp `Authorization` của mentor.
6. profile lỗi (bất kỳ non-2xx) → ném → rollback assessment → phiếu giữ `DRAFT`, trả **503**. Retry an toàn (bước 5 idempotent).
7. commit.
8. **Bù khi commit lỗi sau khi profile đã ghi:** đăng ký `TransactionSynchronization`; nếu `afterCompletion(STATUS_ROLLED_BACK)` mà bước 5 đã chạy xong → gọi bù `POST .../mentor-skills` với `evaluationRef` đó và `records: []` (xoá sạch bằng chứng của phiếu này + recompute). Bù lỗi chỉ log ERROR (sửa tay) — giống DN-07.

**Vì sao idempotent:** `sourceRef` ổn định theo `(evaluation, criterion)`; endpoint profile **thay thế theo nhóm** `evaluationRef` (xoá mọi bằng chứng MENTOR có `sourceRef` thuộc nhóm rồi chèn lại `records`), nên submit lại / retry không nhân đôi; `records: []` = xoá sạch nhóm.

---

## 8. Thay đổi phía profile-service (bổ sung, không đổi schema)

1. **DTO** `MentorEvidenceRequest { String evaluationRef; List<MentorSkillRecord> records }`, `MentorSkillRecord { String skillCode; BigDecimal score; BigDecimal weight; String title; Instant recordedAt; String sourceRef }`.
2. **`SkillProfileService.importMentorEvidence(UUID userId, String evaluationRef, List<MentorSkillRecord> records)`** — `@Transactional`, mẫu theo `importVerifiedRecords`:
   - `requireUser` + `lockProfile(userId)`.
   - resolve `skillCode → skillId` qua `SkillRepository` (code không có trong danh mục → `BadRequestException`).
   - xoá mọi `SkillEvidence` của user có `source=MENTOR` và `sourceRef` thuộc nhóm `evaluationRef` (prefix `"{evaluationRef}:"`).
   - upsert từng record thành `SkillEvidence(source=MENTOR, verified=true, score, weight, recordedAt, title, sourceRef, externalRecordId=null)` theo khoá `(user, skill, MENTOR, sourceRef)`.
   - gọi lại logic `recomputeFromEvidences(userId)` (tách `private` hiện có thành dùng được, hoặc gọi `recomputeSkills` — lưu ý `recomputeSkills` cũng re-apply external_records; vẫn đúng vì nó **giữ** bằng chứng MENTOR. Chọn `recomputeFromEvidences` để không chạm external).
3. **`InternalMentorEvidenceController`** (mới), `POST /internal/profiles/{userId}/mentor-skills`:
   - `@PreAuthorize("hasAnyRole('MENTOR','ADMIN')")` (JWT của mentor được chuyển tiếp).
   - so `X-Internal-Key` bằng `MessageDigest.isEqual`, khoá rỗng → 401 (mẫu `InternalVerifiedSkillController`).
   - gọi `importMentorEvidence`, trả `200` (body gọn, ví dụ số kỹ năng đã đổi — không bắt buộc).
4. **SecurityFilterChain của profile** đã `permitAll`/cho phép `/internal/**` theo mẫu các internal endpoint hiện có — kiểm tra và tái dùng, không nới rộng ngoài `/internal`.

> `skill_evidences.title`, `score`, `weight`, `recorded_at`, `verified` đều `NOT NULL` — request phải điền đủ. `score` MENTOR đã là thang 0–100 (không chuẩn hoá `score/score_max` như nguồn ngoài).

---

## 9. Gateway và cấu hình

**Gateway (`api-gateway/application.yml`):**
- Route `assessment` thêm path: `/api/v1/evaluation-templates`, `/api/v1/evaluation-templates/**`, `/api/v1/evaluations`, `/api/v1/evaluations/**`, và `/api/v1/profiles/*/evaluations`.
- **Thứ tự:** route `assessment` (với `/api/v1/profiles/*/evaluations`) phải đứng **trước** route `profile` (`/api/v1/profiles/**`) để path cụ thể thắng. Kiểm bằng test chuyển tiếp (mẫu gateway test hiện có).

**Cấu hình assessment-service (`.env.example`, `application.yml`):**
- `JWT_SECRET` (chung), `ASSESSMENT_SERVICE_PORT` (8087), `ASSESSMENT_DB_URL/_USER/_PASSWORD` hoặc `POSTGRES_*`, `ASSESSMENT_DB_SCHEMA` (mặc định `assessment`).
- `PROFILE_SERVICE_URL` (`app.profile.base-url`, mặc định `http://localhost:8082`).
- `INTERNAL_SERVICE_KEY` (phải trùng `app.profile.internal-service-key` của profile).
- Flyway `out-of-order: true` (prod) + `ignore-migration-patterns: "*:missing"` (chỉ `application-dev.yml`), như các service khác.

**Cấu hình profile-service:** đã có `app.profile.internal-service-key`; không thêm biến mới.

---

## 10. Frontend (`web/`) — chỉ khối đọc trong hồ sơ ứng viên

- Trên trang hồ sơ ứng viên, thêm khối **"Đánh giá từ mentor"**: danh sách phiếu đã `SUBMITTED` (mentor, bối cảnh, ngày gửi). Bấm một phiếu → xem điểm từng tiêu chí (kỹ năng, mô tả, điểm, nhận xét) và `overallComment`.
- Nguồn dữ liệu: `GET /api/v1/profiles/{userId}/evaluations` qua `src/services/api.ts` (axios chung, tự gắn bearer, chuẩn hoá `ApiError`).
- Thêm service + type trong `web/src/services/` và `web/src/interface/` (mẫu `skill.service.ts` / `interface/skill.ts`). Component trong `src/app/components/`.
- Đọc `web/AGENTS.md` và `web/node_modules/next/dist/docs/` trước khi viết (Next.js 16 có breaking changes). FE chưa có test runner → tự chạy `type-check`/`lint`/`build`.
- Trạng thái rỗng: ứng viên chưa có phiếu → khối hiển thị "Chưa có đánh giá".

---

## 11. Kiểm thử (ánh xạ tiêu chí nghiệm thu)

**assessment-service (MockMvc + H2 `MODE=PostgreSQL`, mẫu `*PingControllerTest`, token bằng `JwtUtils.generateJwtToken`):**
- Submit thiếu điểm 1 tiêu chí → **400**.
- Sửa (`PUT`) hoặc submit phiếu đã `SUBMITTED` → **409**.
- Mentor2 `PUT`/`submit`/`GET` phiếu của mentor1 → **404**.
- `GET /profiles/{userId}/evaluations`: chính chủ xem được; HR xem khi PUBLIC, không PUBLIC → 404; STAFF/ADMIN xem được. (mock internal public-check).
- Mỗi role: ≥1 ca được phép + 1 ca bị chặn.
- Submit khi profile lỗi (mock client ném) → **503**, phiếu vẫn `DRAFT`.
- Submit lần 2 (idempotent) không tạo lời gọi/nhân đôi sai (kiểm qua mock profile client nhận `records` đúng + `evaluationRef`).

**profile-service (bổ sung, mẫu `InternalVerifiedSkillsApiTest`):**
- `POST /internal/profiles/{userId}/mentor-skills` sai/thiếu `X-Internal-Key` → 401; sai role → 403.
- Ghi bằng chứng MENTOR verified → kỹ năng tương ứng có evidence `MENTOR`, `recomputeFromEvidences` đổi `verifiedScore`/`level` (tiêu chí "chỉ số đổi"). Dùng calculator HS-01, không hard-code điểm.
- Gửi lại cùng `evaluationRef` → thay thế, không nhân đôi. Gửi `records: []` → xoá sạch nhóm, điểm trở lại trạng thái trước (chỉ còn LMS/EXAM/PM/SELF).
- `skillCode` lạ → 400.

**gateway:** chuyển tiếp `/api/v1/profiles/{id}/evaluations` → assessment (không rơi vào profile), và `/api/v1/evaluations/**` → assessment; giữ `Authorization`.

**Chạy:** `mvn -f server/pom.xml -pl services/assessment-service -am test` và `-pl services/profile-service -am test`; toàn bộ `mvn -f server/pom.xml clean test` trước PR. Test recruitment/DB theo ghi chú máy (không ảnh hưởng DG-01).

---

## 12. Giao nộp (theo đề)

- PR vào `test`, tiêu đề bắt đầu `[DG-01]`.
- Nội dung PR: cách chạy (assessment + profile + gateway, biến môi trường), dữ liệu mẫu (2 template seed + tài khoản mentor/ứng viên mẫu), ảnh màn hình khối "Đánh giá từ mentor".
- **OpenAPI cập nhật:** springdoc tự sinh tại `/assessment/api-docs`; thêm `@Operation`/`@ApiResponse` ghi role + mã lỗi cho endpoint mới; thêm dòng assessment vào Swagger UI gateway (đã có sẵn trong `application.yml`). Cập nhật tài liệu API trong `docs/api/` nếu nhóm yêu cầu file tĩnh.
- Cập nhật ERD (`docs/database/erd.md`) với 4 bảng mới của schema `assessment`.
- Một bạn trong nhóm review trước, mentor duyệt PR.

---

## 13. Phần để lại cho builder (quyết định nhỏ đã chốt / cần chốt khi plan)

- **Đã chốt:** D1 (`skill_code`), D2 (assessment phục vụ `/profiles/{userId}/evaluations`, dùng `public-candidates` để kiểm PUBLIC), mẫu DN-07 cho submit, endpoint internal thay-thế-theo-nhóm.
- **Builder đối chiếu khi plan:** ánh xạ 5+ tên kỹ năng của 2 template → `skill_code` thật trong `docs/conventions.md`; trọng số mặc định từng tiêu chí; `mentorName`/`skillName` trong response đọc từ đâu (assessment không có bảng users/skills — hoặc bỏ tên, chỉ trả id/code; hoặc lấy tên skill kèm theo trong cùng internal/skills call). *Đề xuất:* response trả `skillCode` + `description` (đủ hiển thị), `mentorName` để trống ở DG-01 hoặc lấy sau; chốt khi plan.
- **Builder xác nhận:** chuỗi Security của profile-service cho `/internal/**` có sẵn cho endpoint mới (không phải thêm cấu hình permit riêng).
```
