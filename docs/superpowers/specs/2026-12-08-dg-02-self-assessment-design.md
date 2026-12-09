# DG-02 — Ứng viên tự đánh giá và so sánh với kết quả đo (Thiết kế)

- **Ngày:** 2026-12-08
- **Task:** DG-02 (Đánh giá năng lực)
- **Phụ thuộc:** HS-01 (`skill_scores`, bằng chứng SELF), HS-02 (form tự khai), DG-01 (mẫu phiếu/tiêu chí), DT-01 (mục tiêu của ứng viên)
- **Nhánh/PR:** nhánh `feature/DG-02-self-assessment` tạo từ `test` khi thực thi; PR **vào `test`** (đề ghi "develop", nhóm dùng `test`), tiêu đề bắt đầu `[DG-02]`. Phiên thiết kế này không tạo nhánh, không commit.
- **Chạm tài liệu gốc:** xem mục 8. Kết luận: **không** chạm `docs/mock-contract.md`; `docs/conventions.md` chỉ chạm nếu M7 thấy có bảng hợp đồng nội bộ cần thêm dòng, khi đó dừng và hỏi.

---

## 1. Mục tiêu và lý do

Ứng viên tự chấm 0–100 từng kỹ năng theo cùng khung tiêu chí mà mentor dùng (DG-01), rồi xem màn so sánh với điểm đo (`verified_score`) để biết mình đánh giá **đúng, cao hơn hay thấp hơn** thực tế. Lý do: hiện ứng viên chỉ thấy điểm đo; chưa có công cụ giúp họ hiệu chỉnh cảm nhận về năng lực của mình.

## 2. Goals / Non-goals / Anti-goals

**Goals**
- DB + BE + FE đủ: lưu lần tự đánh giá, giới hạn 1 lần / 7 ngày, ghi `skill_scores.self_score`, API so sánh, hai màn hình.
- Khung lấy theo mục tiêu DT-01 của ứng viên, chưa chọn thì dùng mẫu mặc định.
- Vạch tự đánh giá nằm đúng vị trí điểm; nhãn lệch đúng chiều; kỹ năng chưa có điểm đo không vẽ thanh.

**Non-goals**
- Lịch sử/biểu đồ theo thời gian của các lần tự đánh giá (chỉ lưu, chưa có màn xem).
- Sửa form tự khai HS-02 hoặc UI admin mẫu phiếu (NT-12).
- Cho mentor/HR xem tự đánh giá của ứng viên.

**Anti-goals (thất bại dù chạy được)**
- Lần tự đánh giá lưu xong nhưng `self_score` không đổi, hoặc `self_score` đổi mà không có dòng `self_assessments` (lệch giữa hai service).
- Tự đánh giá làm đổi `verified_score` hoặc bậc năng lực (SELF không bao giờ được tính vào điểm xác minh).
- DG-02 xoá điểm tự khai HS-02 của kỹ năng nằm ngoài khung.
- Gửi hai lần song song vẫn lọt qua giới hạn 7 ngày.

## 3. Ràng buộc

- Kiến trúc theo CLAUDE.md: controller map sau khi gateway bỏ `/api/v1`; trả thẳng DTO; lỗi `{code, message, errors?}`; vai trò `@PreAuthorize(Roles.CANDIDATE)`; chủ sở hữu luôn lấy từ JWT, không nhận `userId` từ client.
- `assessment-service` (8087) sở hữu bảng mới. Gọi `profile-service` và `learning-service` qua HTTP trong `client/`, URL từ cấu hình, không gõ cứng cổng. Mẫu: `HttpProfileEvidenceClient` (DG-01), khoá `X-Internal-Key` cho endpoint `/internal/**`, chuyển tiếp `Authorization` khi gọi endpoint người dùng.
- Không FK chéo service. `skill_id` là UUID danh mục của profile-service.
- Migration Flyway mới `V4` của assessment chạy được cả PostgreSQL và H2 `MODE=PostgreSQL`. Test không cần Postgres.
- Thang bậc/biên: điểm 0–100, không làm tròn trước khi so; ngưỡng lệch **> 15** (đúng 15 là `MATCH`).

## 4. Các phương án đã cân nhắc (đã chọn cùng người dùng)

**Ghi `self_score`:** (A) endpoint nội bộ ở profile-service ghi SELF theo kiểu gộp, dùng chung cơ chế bằng chứng SELF của HS-02 — **chọn**; (B) chỉ ghi `self_score`, không tạo bằng chứng — loại vì HS-02 sẽ xoá/làm lệch ở lần lưu sau; (C) bỏ form HS-02 — loại vì phá tính năng đã merge.

**Ghép khung theo vị trí mục tiêu:** (1) thêm cột `target_position_code` vào `evaluation_templates` và seed thêm 3 mẫu — **chọn**; (2) so chuỗi tên — loại vì dễ vỡ; (3) lấy kỹ năng từ `position_skills` — loại vì sai yêu cầu "khung DG-01".

## 5. Thiết kế

### 5.1 Dữ liệu (assessment, `V4__self_assessments.sql`)

```
self_assessments(id uuid PK, user_id uuid NOT NULL, template_id uuid NOT NULL FK evaluation_templates, submitted_at timestamptz NOT NULL)  -- INDEX (user_id, submitted_at DESC)
self_assessment_scores(assessment_id uuid FK ON DELETE CASCADE, skill_id uuid NOT NULL, score integer NOT NULL CHECK 0..100, note text NULL, PK (assessment_id, skill_id))
evaluation_templates ADD target_position_code varchar NULL   -- khớp target_positions.code của learning-service
self_assessment_locks(user_id uuid PK)                         -- khoá nhẹ 1 dòng/user, xem 5.3
```

Lưu ý khi viết SQL: dùng `TIMESTAMP WITH TIME ZONE` (H2 `MODE=PostgreSQL` không hiểu `TIMESTAMPTZ`), không ghi tiền tố schema (schema đổi được qua `ASSESSMENT_DB_SCHEMA`).

Seed (cùng `V4` hoặc `V5`): 3 mẫu mới (Frontend ReactJS Fresher, Tester, Fullstack) với `target_position_code` đúng mã của learning-service: `FRONTEND_REACT_FRESHER`, `TESTER`, `FULLSTACK` (mẫu Java Backend gắn `JAVA_BACKEND_FRESHER`). Tiêu chí chỉ dùng **19 mã kỹ năng gốc** của `docs/conventions.md` mục 6, khớp `position_skills` của DT-01 (đối chiếu, thiếu mã thì báo, không bịa). Không dùng 26 mã thêm ở profile V20 vì chưa có điểm đo, và `ENGLISH` đã bị bỏ; mẫu thực tập Java Backend gắn `JAVA_BACKEND_FRESHER`. Mẫu **mặc định** = mẫu phỏng vấn chung `a1000000-…-000000000002` (không có `target_position_code`). Mẫu seed dùng `context` hợp lệ sẵn có (`INTERNSHIP`/`INTERVIEW`).

Admin API (NT-12): thêm trường tuỳ chọn `targetPositionCode` vào DTO tạo/sửa mẫu; khi request **không** gửi trường này thì cập nhật **không được xoá** giá trị cũ (UI admin hiện tại không biết trường này). Không sửa UI admin. Thêm: cờ `inUse` của `AdminTemplateService` (xem/sửa/xoá) phải tính cả `self_assessments`, nếu không xoá mẫu đã có tự đánh giá sẽ lỗi FK 500. Giữ constructor 5 tham số của `EvaluationTemplate` (test cũ đang dùng).

### 5.2 profile-service — endpoint nội bộ (M1)

`POST /internal/profiles/{userId}/self-scores`, body `[{skillId, score}]`, bảo vệ bằng `X-Internal-Key` (so khoá bằng `MessageDigest.isEqual`, khoá rỗng từ chối tất cả). Hành vi: **gộp** — lấy danh sách SELF hiện có của user, ghi đè/thêm các kỹ năng trong body, giữ nguyên các kỹ năng khác, rồi đi qua cùng đường xử lý với `PUT /profiles/me/self-skills` (cùng khoá user, cùng kiểm tra kỹ năng, cùng ghi bằng chứng SELF + `skill_scores.self_score` trong một transaction). Kỹ năng không tồn tại/trùng/điểm ngoài 0–100 → 400, không lưu một phần. Không đụng `verified_score`, bằng chứng khác, bậc. Chi tiết bắt buộc:
- Body dùng field `score` (khác `selfScore` của `SelfSkillRequest`).
- `ProfileSecurityConfig` bắt JWT ở `/internal/**` (`anyRequest().authenticated()`), nên endpoint yêu cầu **cả** `X-Internal-Key` **và** `Authorization` của ứng viên (như `InternalMentorEvidenceController`/`HttpProfileEvidenceClient`). `{userId}` trong đường dẫn phải bằng `sub` của JWT, khác thì 403.
- Khoá nội bộ ở profile đọc từ `app.profile.internal-service-key`, khác tên cấu hình ở assessment: client assessment phải gửi đúng giá trị khoá của profile.
- Phải gọi `lockProfile(userId)` **trước** khi đọc danh sách SELF hiện có, để không mất cập nhật khi chạy song song với `PUT /profiles/me/self-skills`.
- Giữ luật hiện có: không chọn mới được kỹ năng đã `active = false`.

### 5.3 assessment-service API (CANDIDATE)

| Method | Đường dẫn | Hành vi |
| --- | --- | --- |
| GET | `/me/self-assessment/template` | `{templateId, name, isDefault, target{type,name}?, nextAllowedAt, skills:[{skillId, code, name, description}]}`. `nextAllowedAt` là `null` khi được gửi; có giá trị khi còn bị khoá 7 ngày, để màn hình hiện khoá ngay khi mở mà không phải bấm Gửi mới nhận 409. Lấy `GET /me/target` của learning: có mục tiêu loại `POSITION` thì tìm mẫu `active` có `target_position_code` = code của vị trí (đổi id→code qua `GET /target-positions`); không có mẫu / chưa chọn / mục tiêu là `JOB` / learning không trả mục tiêu → mẫu mặc định. Mỗi kỹ năng một dòng (gộp tiêu chí trùng `skill_code`, ghép mô tả). `skillId` resolve từ danh mục profile-service. |
| POST | `/me/self-assessments` | Body `{templateId, scores:[{skillId, score, note?}]}`. Kiểm tra: mẫu tồn tại và `active`; `scores` đúng bằng tập kỹ năng của mẫu (đủ, không thừa, không trùng); `score` 0–100 nguyên. Giới hạn: nếu lần gửi gần nhất của user có `submitted_at > now − 7 ngày` → **409** `SELF_ASSESSMENT_TOO_SOON` kèm `nextAllowedAt`. Lưu `self_assessments` + `scores`, rồi gọi endpoint nội bộ 5.2 trong cùng transaction; lỗi/timeout profile → rollback, **503** `EXTERNAL_UNAVAILABLE` (mẫu DN-07). Trả `201 {id, templateId, submittedAt, nextAllowedAt}`. |
| GET | `/me/skill-comparison` | `[{skill{id,code,name}, measured, self, gap, flag}]`, đọc `GET /profiles/me/skills` (chuyển tiếp JWT). Liệt kê các kỹ năng có `self` khác null (từ DG-02 hoặc HS-02). `gap = self − measured`; `|gap| > 15` → `OVER` (gap dương) / `UNDER` (gap âm), ngược lại `MATCH`. `measured` null → `gap` null, `flag` null. Danh sách rỗng khi chưa tự đánh giá. |

Cửa sổ 7 ngày tính **trượt** theo `submitted_at` của lần gửi gần nhất, không theo tuần lịch. Hai lần gửi đồng thời của cùng user phải bị tuần tự hoá để chỉ một lần lọt. Lần gửi đầu chưa có dòng nào trong `self_assessments`, nên `SELECT … FOR UPDATE` trên bảng đó không đủ: dùng bảng khoá `self_assessment_locks` (1 dòng/user, tạo bằng chèn-nếu-chưa-có rồi khoá ghi `PESSIMISTIC_WRITE`), chạy được cả PostgreSQL và H2.

Quy tắc lỗi và nhất quán:
- Lỗi/404/timeout của **learning-service** khi lấy mục tiêu → rơi về mẫu mặc định, **không** trả 503. Chỉ lỗi của **profile-service** mới trả 503 `EXTERNAL_UNAVAILABLE`.
- Khi `POST`: `saveAndFlush` `self_assessments` + `scores` **trước** khi gọi profile, để lỗi ràng buộc DB nổ sớm, trước khi profile commit transaction riêng của nó.
- **Giới hạn đã biết — ghi sang profile không nguyên tử (cần nhắc lại ở tài liệu M7):** lời gọi `POST /internal/profiles/{userId}/self-scores` chạy qua HTTP **trong khi** transaction của assessment vẫn giữ hàng `self_assessment_locks` ở `FOR UPDATE`. Hai kho dữ liệu không được cập nhật nguyên tử: nếu profile commit xong nhưng commit ở assessment lỗi thì profile đã có điểm tự chấm mà assessment không lưu lần gửi (hiếm; là thiếu bền vững, không phải sai hành vi — lần gửi lại sẽ ghi đè điểm profile). Thời gian giữ khoá **bị chặn trên** bởi `connect/read-timeout` của `ProfileSkillClient`, không vô hạn. Không đặt `lock_timeout` ở DB cho `findForUpdateByUserId`: PostgreSQL không tôn trọng `jakarta.persistence.lock.timeout` dương (chỉ hỗ trợ `NOWAIT`), và lần gửi song song đang chờ khoá vẫn kết thúc sạch bằng **409** sau khi luồng kia commit, nên thêm `lock_timeout` chỉ biến một lần chờ hiếm thành lỗi khoá, không có lợi.
- Hàng `self_assessment_locks` chỉ tạo một lần cho mỗi người dùng: `ensureLockRow` đọc `existsById` trước, đã có thì không mở transaction `REQUIRES_NEW` và không chèn, nên các lần gửi sau chỉ dùng một connection và không ghi dòng `ERROR` trùng khoá vào log Postgres.
- Lỗi 409 trả `nextAllowedAt` ở cấp ngoài của body **và** trong `errors: {nextAllowedAt}`, vì `web/src/services/api.ts` chuẩn hoá lỗi thành `ApiError` và chỉ giữ `status, code, message, errors`.
- Cấu hình mới: `app.learning.base-url: ${LEARNING_SERVICE_URL:http://localhost:8084}` trong `application.yml`; thêm `LEARNING_SERVICE_URL: http://learning-service:8084` vào khối `assessment-service` của `compose.yaml` và vào `.env.example`, nếu không container sẽ gọi nhầm `localhost`.

Gateway: thêm `/api/v1/me/self-assessment/**`, `/api/v1/me/self-assessments`, `/api/v1/me/skill-comparison` vào route `assessment` (không trùng route `learning` đang giữ `/me/target`, `/me/gap-analysis`).

### 5.4 Giao diện (web, `src/app/(pages)/(app)/candidate/`)

- **Tự đánh giá** `/candidate/self-assessment`: mỗi kỹ năng một thanh trượt 0–100 (hiện số), một ô ghi chú; nút Gửi. Hiện tên khung và "Theo mục tiêu: …" hoặc "Khung mặc định". Nếu đang bị khoá 7 ngày: thay form bằng thông báo kèm ngày được gửi lại và nút sang màn so sánh. Thành công → chuyển sang màn so sánh.
- **So sánh** `/candidate/skill-comparison`: mỗi kỹ năng một thanh ngang (độ dài = điểm đo) và một vạch dọc tại đúng `left = self%`. Nhãn "Tự đánh giá cao hơn thực tế" (OVER) / "thấp hơn thực tế" (UNDER); `MATCH` không nhãn lệch. Điểm đo null → **không vẽ thanh**, ghi "Chưa có dữ liệu đo" (vạch tự đánh giá vẫn hiện). Rỗng → gợi ý đi tự đánh giá.
- Thêm lối vào từ menu và hồ sơ ứng viên. Menu ứng viên có **hai nơi** phải sửa cùng lúc: `src/config/menu.ts` (`ROLE_MENU.CANDIDATE`) và `public-header.tsx` (`CANDIDATE_NAV`, lọc theo href cứng); kiểm tra không tràn ngang ở 390px (`candidate-topbar.spec.ts`).
- `web/src/app/components/ui/` chưa có `slider` và `textarea`: tự dựng bằng `@base-ui/react/slider` hoặc `<input type="range">` + `<textarea>`, theo token trong `DESIGN.md`. Form dùng react-hook-form + zod qua `@/helper/zod-resolver` (dự án không cài `@hookform/resolvers`). TanStack Query: mọi `queryKey` gắn `viewerId` từ `useAuthStore`, `retry: false` cho query có thể trả 503. Đọc `web/AGENTS.md` trước khi viết code Next.
- Màn Tự đánh giá đọc `nextAllowedAt` từ GET template để hiện khoá ngay; khi `POST` trả 409 thì lấy ngày từ `ApiError.errors.nextAllowedAt`.

## 6. Milestone (mỗi cái chạy và test được riêng)

**M1 — profile-service: endpoint ghi tự khai kiểu gộp** *(độc lập)*
1. Tách phần lõi của `replaceSelfSkills` để dùng chung cho PUT và endpoint gộp.
2. DTO request + controller `POST /internal/profiles/{userId}/self-scores` + kiểm tra khoá nội bộ.
3. Logic gộp (giữ kỹ năng SELF khác, ghi đè kỹ năng trong body) cùng khoá user.
4. Test: gộp không xoá kỹ năng ngoài khung; không đổi `verified_score`/bậc; bằng chứng SELF đúng.
5. Test lỗi: khoá sai/rỗng → 401; skill sai/trùng/điểm ngoài khoảng → 400 và không lưu một phần.
6. Test HS-02 `PUT self-skills` vẫn đạt sau khi tách lõi (hồi quy).
Chạy: `mvn -f server/pom.xml -pl services/profile-service -am test`.

**M2 — assessment: DB, seed, cột ghép vị trí** *(độc lập)*
1. Migration `V4`: hai bảng mới + cột `target_position_code` + index.
2. Seed 3 mẫu mới + gắn mã cho mẫu Java Backend; đối chiếu `skill_code`.
3. Entity + repository cho `self_assessments`, `self_assessment_scores`.
4. Mở rộng entity/DTO/mapper mẫu với `targetPositionCode` (response + admin request).
5. Sửa `AdminTemplateService`: không xoá `targetPositionCode` khi request không gửi.
6. Test schema (CHECK 0–100, FK, cascade) và test seed (đủ 4 mẫu có mã + mẫu mặc định).
7. Test hồi quy admin template (NT-12): sửa `EvaluationTemplateApiTest` và `EvaluationSchemaTest` đang assert cứng số mẫu (2 mẫu, theo từng `context`) cho khớp seed mới; thêm ca `inUse` tính cả `self_assessments`.
Chạy: `mvn … -pl services/assessment-service -am test`.

**M3 — assessment: lấy khung và gửi tự đánh giá** *(cần M1, M2; client có thể giả lập)*
1. Client `learning` (`/me/target`, `/target-positions`) và client `profile` (danh mục `/skills`, gọi endpoint M1).
2. `SelfAssessmentTemplateService`: chọn mẫu theo mục tiêu, mặc định, gộp kỹ năng, resolve `skillId`.
3. `GET /me/self-assessment/template` + controller `@PreAuthorize(Roles.CANDIDATE)`.
4. `SelfAssessmentService.submit`: kiểm tra tập kỹ năng/điểm, giới hạn 7 ngày, tuần tự hoá theo user.
5. Gọi profile trong transaction, rollback + 503 khi lỗi; mã lỗi `SELF_ASSESSMENT_TOO_SOON` kèm `nextAllowedAt`.
6. `POST /me/self-assessments` + DTO request/response.
7. Test: lần 2 trong 7 ngày → 409; sau 7 ngày được; đúng ngày thứ 7 theo biên; hai lần song song chỉ một lọt.
8. Test: profile lỗi → không còn dòng nào trong DB; sai vai trò 403, thiếu JWT 401; skillId lạ/thiếu/trùng → 400.
9. Thêm route gateway + ca mới trong `AssessmentRouteIntegrationTest`; thêm bảng khoá `self_assessment_locks` (migration), cấu hình `app.learning.base-url`, `LEARNING_SERVICE_URL` trong `compose.yaml` và `.env.example`.

**M4 — assessment: API so sánh** *(cần M1 cho dữ liệu thật; test bằng client giả lập)*
1. Dùng lại client profile đọc `GET /profiles/me/skills`.
2. `SkillComparisonCalculator` thuần (gap, flag, ngưỡng 15) — dễ test đơn vị.
3. `SkillComparisonService` + `GET /me/skill-comparison` + DTO.
4. Test biên: lệch 15 → MATCH, 15.01/16 → OVER/UNDER đúng chiều; measured null → gap/flag null.
5. Test: không có self → `[]`; self chỉ từ HS-02 vẫn xuất hiện.
6. Test phân quyền (chỉ chủ JWT, không nhận userId từ client); profile lỗi → 503.

**M5 — Web: màn Tự đánh giá** *(độc lập với M4; dựa hợp đồng M3, dùng dữ liệu giả để dev)*
1. Kiểu `interface/self-assessment.ts` + `services/self-assessment.service.ts`.
2. Hook TanStack Query cho template/gửi.
3. Trang `/candidate/self-assessment` + component form (thanh trượt + ghi chú + zod); tự dựng slider/textarea vì `ui/` chưa có.
4. Trạng thái: đang tải, lỗi 503, bị khoá 7 ngày (409, ngày gửi lại).
5. Lối vào: sửa cả `config/menu.ts` lẫn `public-header.tsx`, và lối từ hồ sơ ứng viên; đọc `nextAllowedAt` từ `ApiError.errors` khi 409.
6. Playwright e2e: gửi thành công; lần hai thấy khoá; mẫu mặc định vs theo mục tiêu.
7. `type-check`, `lint`, `build` đạt.

**M6 — Web: màn So sánh** *(độc lập với M5)*
1. Kiểu + service + hook cho `/me/skill-comparison`.
2. Component `ComparisonBar`: thanh đo + vạch dọc đặt `left` theo %.
3. Nhãn OVER/UNDER, không nhãn khi MATCH.
4. Trường hợp `measured` null: không vẽ thanh, ghi "Chưa có dữ liệu đo".
5. Trạng thái rỗng/lỗi/đang tải.
6. Playwright e2e: vạch đúng vị trí (kiểm style `left`), nhãn đúng chiều, ghi chú không có dữ liệu đo.
7. `type-check`, `lint`, `build` đạt.

**M7 — Tài liệu, dữ liệu mẫu, OpenAPI, PR** *(cần M1–M6)*
1. OpenAPI: endpoint mới + trường `targetPositionCode` (file OpenAPI của assessment; chưa có thì tạo `docs/api/dg02-openapi.yaml`).
2. `docs/api/DG-02-self-assessment.md` (hợp đồng, quy tắc, cách chạy) + `DG-02.http`.
3. Cập nhật `docs/database/erd.md` (quy tắc đầu file: đổi bảng thì cập nhật cùng PR) và bảng đường dẫn `assessment-service` trong `docs/architecture/service-conventions.md` (hai file này không phải `conventions.md`).
4. Dữ liệu mẫu: ba ứng viên mẫu (một OVER, một UNDER, một chưa có điểm đo) và cách tạo lại.
5. Chạy tay toàn luồng với dev profile; chụp ảnh hai màn vào `docs/api/screenshots/`.
6. Chạy `mvn -f server/pom.xml clean test`, `type-check`, `lint`, `build`.
7. `git status --short` sạch file cá nhân; mở PR vào `test`, tiêu đề `[DG-02] …`; mô tả có cách chạy, dữ liệu mẫu, ảnh, OpenAPI. Một bạn review, mentor duyệt.

## 7. Để builder tự quyết
Cơ chế tuần tự hoá theo user; tên lớp/DTO chi tiết; cách nhóm kỹ năng trên màn hình; có dùng component thanh trượt sẵn có của shadcn hay không; ví dụ số liệu mẫu cụ thể.

## 8. Chạm tài liệu gốc
- `docs/mock-contract.md`: **không chạm** (không gọi hệ thống ngoài mới).
- `docs/conventions.md`: **không chạm** theo thiết kế; endpoint nội bộ mới và cột mới ghi vào tài liệu DG-02 và OpenAPI. Nếu ở M7 thấy conventions liệt kê hợp đồng nội bộ cần thêm dòng, **dừng và hỏi**.

## 9. Các lựa chọn do tôi tự quyết (người dùng chưa duyệt từng cái)
- Lệch đúng 15 là `MATCH`; `measured` null thì `flag` null (đề chỉ liệt kê OVER|UNDER|MATCH).
- So sánh chỉ liệt kê kỹ năng đã có `self` (kể cả từ HS-02); kỹ năng chỉ có điểm đo không hiện.
- Phải chấm đủ mọi kỹ năng của khung; ghi chú tuỳ chọn.
- Mã lỗi giới hạn là 409 (đề cho phép 409 hoặc 429).
- Mục tiêu loại `JOB` dùng mẫu mặc định.
- Cửa sổ 7 ngày trượt theo `submitted_at`.
- Đọc điểm so sánh từ `GET /profiles/me/skills`, không thêm endpoint nội bộ đọc.
