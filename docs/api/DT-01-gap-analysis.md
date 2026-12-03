# DT-01 · Phân tích khoảng thiếu năng lực theo vị trí mục tiêu hoặc JD

| Mục | Giá trị |
| --- | --- |
| Mã task | DT-01 |
| Service | `learning-service` (8084) qua `api-gateway` (8080); gọi nội bộ `profile-service` (8082) và `company-service` (8085) |
| Frontend | `/candidate/gap-analysis`; nút "Phân tích so với JD này" ở `/candidate/jobs/[jobId]`; mục menu "Phân tích kỹ năng" |
| Phụ thuộc | HS-01 (`verified_score`), DN-02 (`job_skills`), NT-02 (phân quyền) |
| OpenAPI | [dt01-openapi.yaml](dt01-openapi.yaml) (4 endpoint của learning-service), [company-openapi.yaml](company-openapi.yaml) (endpoint nội bộ `/internal/jobs/{jobId}/skills`) |
| Request mẫu | [DT-01.http](DT-01.http) |
| Thiết kế | [spec DT-01](../superpowers/specs/2026-12-02-dt-01-gap-analysis-design.md) |

## 1. Mục tiêu

Cho ứng viên thấy còn thiếu bao nhiêu điểm ở từng kỹ năng so với một **vị trí mục tiêu** (chọn từ danh sách mẫu) hoặc một **JD** đã duyệt, kèm `readiness` (tỉ lệ kỹ năng đã đạt) và mức ưu tiên. Chỉ dùng `verified_score`.

Ngoài phạm vi:

- Gợi ý khoá học và lộ trình: thuộc DT-02, DT-03.
- API quản trị vị trí mục tiêu: không có. Bốn vị trí là dữ liệu seed.

## 2. Cơ sở dữ liệu

Schema `learning`, migration `V1__gap_analysis.sql` (bốn bảng) và `V2__seed_positions.sql` (seed bốn vị trí). Sơ đồ đầy đủ ở [erd.md](../database/erd.md).

| Bảng | Cột chính | Ghi chú |
| --- | --- | --- |
| `target_positions` | `id`, `code` (duy nhất), `name`, `description` | Seed 4 vị trí |
| `position_skills` | `position_id`, `skill_id`, `mandatory`, `min_score` (1..100) | Khoá chính `(position_id, skill_id)`. `skill_id` là id danh mục của profile-service, không có khoá ngoại chéo service |
| `candidate_targets` | `user_id` (khoá chính), `position_id`, `job_id`, `chosen_at` | Đúng một trong `position_id` / `job_id` khác NULL. Mỗi ứng viên một dòng, đổi mục tiêu là ghi đè |
| `gap_results` | `user_id`, `target_type` (`POSITION` / `JOB`), `target_id`, `skill_id`, `mandatory`, `required`, `current`, `gap`, `computed_at` | Snapshot kết quả cho DT-02, DT-03. DT-01 không đọc lại. `CHECK (gap >= 0)` |

`gap_results` lưu **cả kỹ năng đã đạt** (`gap = 0`) để dựng lại `readiness`. API chỉ trả các dòng có `gap > 0`.

## 3. API

Qua gateway `http://localhost:8080/api/v1`. Vai trò: `CANDIDATE`. Người gọi lấy từ JWT, client không gửi `userId`. Thành công trả thẳng DTO, lỗi là `{code, message}`. Chi tiết ở [dt01-openapi.yaml](dt01-openapi.yaml).

| Endpoint | Thành công | Lỗi chính |
| --- | --- | --- |
| `GET /target-positions` | 200 `[{id, code, name, description, skillCount}]`, xếp theo `id` tăng dần | 401, 403 |
| `PUT /me/target` | 200 `{type, id, name}`. Body `{positionId}` hoặc `{jobId}`, đúng một trường | 400 `VALIDATION_ERROR` (thiếu cả hai hoặc có cả hai), 400 `BAD_REQUEST` (id không phải UUID), 404 (vị trí hoặc JD không có), 503 `EXTERNAL_UNAVAILABLE` |
| `GET /me/target` | 200 `{type, id, name}` | 404 `TARGET_NOT_SET` (chưa chọn), 503 |
| `GET /me/gap-analysis?jobId=` | 200 `GapAnalysis` | 404 `TARGET_NOT_SET`, 404 `NOT_FOUND` (JD không hợp lệ), 503 `EXTERNAL_UNAVAILABLE` |

Mọi endpoint còn có 401 `UNAUTHORIZED`, 403 `FORBIDDEN` (sai vai trò), 403 `MUST_CHANGE_PASSWORD`.

Ví dụ phản hồi `GapAnalysis` (JSON dùng dấu chấm; `current`, `gap` có 2 chữ số thập phân, `required` là số nguyên):

```json
{
  "target": { "type": "POSITION", "id": "00000000-0000-0000-0004-000000000001", "name": "Java Backend Fresher" },
  "readiness": 50,
  "items": [
    {
      "skill": { "id": "…", "code": "OOP", "name": "Lập trình hướng đối tượng" },
      "mandatory": true,
      "required": 60,
      "current": 0.00,
      "gap": 60.00,
      "priority": "HIGH"
    }
  ]
}
```

Quy tắc cần nhớ:

- **Xem thử không đổi mục tiêu.** `?jobId=` chỉ phân tích JD đó. Chỉ `PUT /me/target` mới đổi mục tiêu đã lưu.
- Không có `jobId` thì dùng mục tiêu đã lưu; chưa chọn thì 404 `TARGET_NOT_SET`.
- Mỗi lần gọi `gap-analysis` tính lại từ đầu và ghi lại snapshot `gap_results` (kể cả khi xem thử `?jobId=`).
- Lỗi profile hoặc company → 503 `EXTERNAL_UNAVAILABLE`. Không thử lại, **không bao giờ trả điểm 0 giả**, và không ghi đè snapshot cũ.
- Tên kỹ năng lấy từ `GET /skills` của profile-service. Mã không có trong danh mục thì dùng chính `skillId` làm `name` và `code`.

### Liên service

| Từ | Tới | Endpoint | Bảo vệ |
| --- | --- | --- | --- |
| learning | profile (8082) | điểm xác minh của ứng viên, danh mục `GET /skills` | `X-Internal-Key` |
| learning | company (8085) | `GET /internal/jobs/{jobId}/skills` trả `{jobId, title, status, skills:[{skillId, required, minScore}]}` | `X-Internal-Key`, không qua gateway |

Cấu hình của learning-service: `PROFILE_SERVICE_URL`, `COMPANY_SERVICE_URL`, `INTERNAL_SERVICE_KEY` (mặc định khớp `dev-internal-key`). Timeout 5 giây, không thử lại. Tên trường của company ánh xạ sang learning: `required` (cờ bắt buộc) thành `mandatory`, `minScore` thành `required`.

## 4. Công thức

Với mỗi kỹ năng của mục tiêu `(skillId, mandatory, required)`:

- `current` = `verified_score` làm tròn 2 chữ số (nửa lên). Không có thì 0. **`self_score` không bao giờ được dùng**: không có đường nào đưa nó vào công thức.
- `gap` = `max(0, required − current)`.
- Kỹ năng **đạt** khi `current ≥ required`. Kỹ năng đạt không nằm trong `items`.
- `readiness` = số kỹ năng đạt / tổng số kỹ năng của mục tiêu × 100, làm tròn nửa lên thành số nguyên. Mục tiêu không có kỹ năng thì 0.
- `priority`:
  - `HIGH` khi `mandatory` và `gap > 20`.
  - `MEDIUM` khi `gap > 10` (gồm cả kỹ năng bắt buộc có `10 < gap ≤ 20`).
  - Còn lại `LOW`.
  - Biên: `gap = 20` → MEDIUM; `gap = 10` → LOW.
- Thứ tự `items`: `gap` giảm dần. Bằng nhau thì kỹ năng bắt buộc trước, rồi `code` tăng dần.

`readiness` đếm số kỹ năng đạt, không có trọng số. Khác điểm khớp DN-06 trong [docs/matching.md](../matching.md).

## 5. Dữ liệu mẫu

Bốn vị trí, id cố định `00000000-0000-0000-0004-00000000000N` (N = 1..4). B = bắt buộc, U = ưu tiên; số đi kèm là `min_score`.

| Vị trí | Mã | Kỹ năng |
| --- | --- | --- |
| Java Backend Fresher | `JAVA_BACKEND_FRESHER` | B: JAVA 70, OOP 60, SQL 60, SPRING_BOOT 60, REST_API 60, GIT 50. U: TESTING 50, DOCKER 40 |
| Frontend ReactJS Fresher | `FRONTEND_REACT_FRESHER` | B: HTML_CSS 70, JAVASCRIPT 70, REACTJS 65, CLEAN_CODE 50, GIT 50. U: REST_API 40, TEAMWORK 40 |
| Tester | `TESTER` | B: TESTING 70, SQL 50, REST_API 55, COMMUNICATION 60, AGILE 50. U: GIT 40, LINUX 40 |
| Fullstack | `FULLSTACK` | B: JAVA 60, SPRING_BOOT 55, SQL 55, JAVASCRIPT 60, REACTJS 60, REST_API 60, GIT 50. U: DOCKER 40, CLEAN_CODE 40 |

JD mẫu **JD7** `00000000-0000-0000-0003-000000000007` "Fresher Java (mẫu DN-06)": Java, SQL, Git đều bắt buộc, `min_score` 60.

Điểm xác minh của ứng viên mẫu lấy từ [docs/matching.md](../matching.md) mục 3 (làm tròn 2 chữ số khi tính):

| Ứng viên | Tài khoản LMS | Java | Spring Boot | SQL | Git |
| --- | --- | --- | --- | --- | --- |
| C1 | `lms-sv-001` | 82,058824 | 79,545455 | 81,153846 | 90 |
| C2 | `lms-sv-002` | 65 | — | 65 | 80 |
| C3 | `lms-sv-003` | 56,111111 | 72 | 58,846154 | — |

Dấu "—" là chưa có điểm xác minh, tính là 0. Đây là điểm **baseline** của demo (`candidates.json`), khớp `matching.md` và các test. **Lưu ý:** `NightlySyncJob` (NT-05) chạy theo lịch có thể thêm bằng chứng thực tập IOC làm đổi điểm live (ví dụ C3 Java còn 53,41 và C1/C3 có thêm REST_API); số trong tài liệu này là baseline trước khi sync chạy.

## 6. Ví dụ tính tay

Các ví dụ này là ca nghiệm thu (request tương ứng trong [DT-01.http](DT-01.http)).

### A. C1 × Java Backend Fresher → `readiness 50`

Đạt 4/8 kỹ năng: Java 82,06 ≥ 70, SQL 81,15 ≥ 60, Spring Boot 79,55 ≥ 60, Git 90 ≥ 50. Bốn kỹ năng này **không có** trong `items`.

| Kỹ năng | Loại | `required` | `current` | `gap` | `priority` |
| --- | --- | --- | --- | --- | --- |
| OOP | bắt buộc | 60 | 0,00 | 60,00 | HIGH |
| REST_API | bắt buộc | 60 | 0,00 | 60,00 | HIGH |
| TESTING | ưu tiên | 50 | 0,00 | 50,00 | MEDIUM |
| DOCKER | ưu tiên | 40 | 0,00 | 40,00 | MEDIUM |

Kết luận: `readiness 50`, 4 kỹ năng thiếu. TESTING là ưu tiên nên không lên HIGH dù `gap` 50.

### B. C3 × Java Backend Fresher → `readiness 13`

Đạt 1/8 kỹ năng: chỉ Spring Boot 72 ≥ 60. 1/8 = 12,5 làm tròn nửa lên thành 13.

| Kỹ năng | Loại | `required` | `current` | `gap` | `priority` |
| --- | --- | --- | --- | --- | --- |
| OOP | bắt buộc | 60 | 0,00 | 60,00 | HIGH |
| REST_API | bắt buộc | 60 | 0,00 | 60,00 | HIGH |
| GIT | bắt buộc | 50 | 0,00 | 50,00 | HIGH |
| TESTING | ưu tiên | 50 | 0,00 | 50,00 | MEDIUM |
| DOCKER | ưu tiên | 40 | 0,00 | 40,00 | MEDIUM |
| JAVA | bắt buộc | 70 | 56,11 | 13,89 | MEDIUM |
| SQL | bắt buộc | 60 | 58,85 | 1,15 | LOW |

Kết luận: `readiness 13` (do làm tròn nửa lên). GIT đứng trước TESTING vì cùng `gap` 50 và GIT bắt buộc. JAVA bắt buộc nhưng `gap` 13,89 ≤ 20 nên chỉ MEDIUM (70 − 56,11 = 13,89). SQL 60 − 58,85 = 1,15 nên LOW.

### C. C3 × JD7 → `readiness 0`

| Kỹ năng | Loại | `required` | `current` | `gap` | `priority` |
| --- | --- | --- | --- | --- | --- |
| GIT | bắt buộc | 60 | 0,00 | 60,00 | HIGH |
| JAVA | bắt buộc | 60 | 56,11 | 3,89 | LOW |
| SQL | bắt buộc | 60 | 58,85 | 1,15 | LOW |

Kết luận: `readiness 0` (0/3 đạt). Java cần 60 chứ không phải 70 của vị trí (60 − 56,11 = 3,89), nên phân tích dùng đúng `min_score` của JD. GIT không có điểm xác minh nên `current` 0.

### D. C2 × JD7 → `readiness 100`, `items: []`

Java 65, SQL 65, Git 80 đều ≥ 60 nên cả 3 kỹ năng đạt.

| Kỹ năng | Loại | `required` | `current` | `gap` | `priority` |
| --- | --- | --- | --- | --- | --- |
| (không có dòng nào) | | | | | |

Kết luận: `readiness 100`, `items` rỗng. Kỹ năng đạt không nằm trong danh sách. Giao diện hiện "Bạn đã đạt mọi kỹ năng yêu cầu".

### Đổi mục tiêu

C1 đặt Java Backend Fresher bằng `PUT /me/target`, rồi đặt Frontend ReactJS Fresher. Ở lần `GET /me/gap-analysis` kế tiếp, `target` và `items` đã đổi theo vị trí mới. Không có dòng cũ nào còn sót lại.

## 7. Lưu ý

- **`mandatory` khác `required`.** `mandatory` là cờ kỹ năng bắt buộc (ánh xạ từ `job_skills.required` của company). `required` là mức điểm yêu cầu (ánh xạ từ `min_score`).
- **Chỉ JD `APPROVED` hoặc `CLOSED` được phân tích.** JD `DRAFT`, `PENDING`, `REJECTED` hoặc không có đều trả 404, để không lộ yêu cầu của JD chưa duyệt.
- **26 mã kỹ năng mới** (V20 của profile-service, id từ `…0021`) chưa có ánh xạ điểm xác minh. JD dùng các mã này vẫn phân tích được nhưng `current` luôn 0. Bốn vị trí mẫu chỉ dùng 19 mã gốc.
- **Mục tiêu đã lưu là JD đã đóng hoặc bị xoá.** `GET /me/target` trả `name: null` và giữ nguyên dòng đã lưu. `GET /me/gap-analysis` trả 404 "Không tìm thấy JD". Ứng viên chọn mục tiêu khác để thoát.
- `current` và `gap` trong JSON luôn có 2 chữ số thập phân.
- **Hai request song song** ghi cùng khoá snapshot: lỗi trùng khoá bị bỏ qua (có ghi log cảnh báo), vẫn trả 200.
- Chỉ dùng `verified_score`. `self_score` không bao giờ được tính.

## 8. Giao diện

Trang `/candidate/gap-analysis` cho ứng viên chọn vị trí từ danh sách (gọi `PUT /me/target`). Trang hiện bảng kỹ năng (yêu cầu, hiện tại, thiếu, badge ưu tiên) và thanh `readiness`. Khi có `?jobId=`, trang hiện dải "Đang xem thử theo JD …" kèm nút **"Đặt làm mục tiêu"**; chỉ khi bấm nút này mới lưu mục tiêu. Ở trang `/candidate/jobs/[jobId]` có nút **"Phân tích so với JD này"** (khách chưa đăng nhập không thấy). Các trạng thái: chưa chọn mục tiêu, rỗng ("Bạn đã đạt mọi kỹ năng yêu cầu") và lỗi (503 báo không lấy được dữ liệu, không báo "đã đạt").

Ảnh nghiệm thu ở `docs/design/gap-analysis/`. Ảnh chụp bằng **API fixture** (API giả), không phải dữ liệu thật từ backend.

## 9. Cách chạy

Cần Docker (Postgres, MailHog), Java 21 + Maven, Node 24. Mỗi lệnh chạy từ gốc repo, mỗi tiến trình dài một terminal.

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/company-service,services/learning-service,api-gateway -am install -DskipTests
```

Đặt biến môi trường **trong mỗi terminal chạy Java** (PowerShell: `$env:INTERNAL_SERVICE_KEY="dev-internal-key"`):

```bash
export INTERNAL_SERVICE_KEY=dev-internal-key          # company, profile VÀ learning (cùng giá trị)
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"        # :8081, tài khoản ứng viên mẫu (chạy trước)
PROFILE_DEMO_DATA_ENABLED=true mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8082, điểm kỹ năng mẫu
mvn -f server/services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"         # :8085, seed JD6, JD7
mvn -f server/services/learning-service/pom.xml spring-boot:run                                         # :8084
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/candidate/gap-analysis
```

Lưu ý:

- **`INTERNAL_SERVICE_KEY=dev-internal-key` phải đặt cho cả company, profile và learning.** Khoá rỗng từ chối mọi lời gọi nội bộ, khi đó API trả 503 `EXTERNAL_UNAVAILABLE`.
- profile-service phải chạy profile `dev` **và** `PROFILE_DEMO_DATA_ENABLED=true`, nếu không không có điểm kỹ năng mẫu. Identity chạy profile `dev` trước để có tài khoản ứng viên.
- UUID ứng viên khác nhau theo từng database. Lấy bằng:

  ```sql
  select id, lms_user_id from public.users where role='CANDIDATE';
  ```

  `lms-sv-001` = C1, `lms-sv-002` = C2, `lms-sv-003` = C3. Điền vào đầu `DT-01.http` nếu file cần.
- Chạy lại `DT-01.http` từ đầu: `delete from learning.candidate_targets;`.
- Trên PowerShell đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy. Không dùng `-am spring-boot:run`.
- Tài khoản mẫu: mật khẩu `Test@123`; xem [service-conventions.md](../architecture/service-conventions.md) cho cổng và định tuyến.
- Test backend: `mvn -f server/pom.xml clean test`.
- Frontend (trong `web/`): `npm run type-check`, `npm run lint`, `npm run build`, `npx playwright test e2e/dt01-gap-analysis.spec.ts`.

## 10. Ca kiểm thử và tiêu chí nghiệm thu

Backend (`server/services/learning-service/src/test/java/com/rikkei/jobs/learning`): `GapCalculatorTest`, `GapAnalysisApiTest`, `CandidateTargetApiTest`, `TargetPositionApiTest`, `TargetRequirementResolverTest`, `GapResultWriterTest`, `PositionSeedTest`, `GapAnalysisSchemaTest`, `HttpProfileSkillClientTest`, `HttpJobSkillClientTest`, `HttpSkillCatalogClientTest` và các test mapper, entity, exception handler.

| # | Ca | Tiêu chí |
| --- | --- | --- |
| 1 | Ví dụ A: C1 × Java Backend Fresher | `readiness 50`; `items` đúng thứ tự OOP, REST_API, TESTING, DOCKER |
| 2 | Ví dụ B: C3 × Java Backend Fresher | `readiness 13`; thứ tự OOP, REST_API, GIT, TESTING, DOCKER, JAVA, SQL |
| 3 | Ví dụ C: C3 × JD7 | `readiness 0`; dùng `min_score` 60 của JD |
| 4 | Ví dụ D: C2 × JD7 | `readiness 100`, `items: []` |
| 5 | Mã lỗi chính | 404 `TARGET_NOT_SET`, 404 `NOT_FOUND` (JD không hợp lệ), 400 `VALIDATION_ERROR`, 503 `EXTERNAL_UNAVAILABLE` |
| 6 | Tự khai không được dùng | Kỹ năng chỉ có `self_score` vẫn có `current` 0 |
| 7 | Đổi mục tiêu | `target` và `items` đổi ở lần `GET` kế tiếp |
| 8 | Xem thử `?jobId=` | Không đổi `candidate_targets` |
| 9 | Lỗi 503 | Không ghi đè snapshot `gap_results` cũ |

Frontend: 9 kịch bản Playwright ở `web/e2e/dt01-gap-analysis.spec.ts` (API giả, không cần backend):

1. Chưa chọn mục tiêu.
2. Chọn vị trí và lưu.
3. Xem thử không lưu, chỉ lưu khi bấm "Đặt làm mục tiêu".
4. Không còn kỹ năng thiếu.
5. Lỗi 503 không báo "đã đạt".
6. JD xem thử không tồn tại.
7. Mục tiêu đã lưu là JD đã mất.
8. Nút "Phân tích so với JD này" (khách không thấy).
9. 360 px không tràn ngang.

Ảnh nghiệm thu: `docs/design/gap-analysis/` (18 ảnh: 3 cỡ × 3 trạng thái × viewport/toàn trang).

## 11. Trạng thái xác minh

| Hạng mục | Kết quả | Ghi chú |
| --- | --- | --- |
| Chạy thật `DT-01.http` (bốn ví dụ) | đạt | Luồng, 8 ca lỗi (đúng mã) và snapshot `gap_results` (có cả dòng `gap = 0`) chạy thật đúng; số ví dụ baseline (readiness 50/13/0/100) khớp công thức có test `GapCalculatorTest` và `GapAnalysisApiTest`. Điểm live đổi sau NT-05 nightly-sync (xem mục 5) |
| `mvn clean test` | đạt | BUILD SUCCESS, 1282 test, 0 lỗi (gồm learning-service và recruitment-service) |
| `npm run lint` / `build` | đạt | `type-check`, `lint`, `build` đều qua; Playwright 23/23 (9 kịch bản DT-01 + hồi quy DN-04, topbar) |
| Ảnh màn hình | đạt | `docs/design/gap-analysis/` đủ 18 ảnh, 3 trạng thái × 3 cỡ |

## 12. Checklist nộp PR

- [ ] Nhánh `feature/DT-01-gap-analysis`, PR **vào `test`** (không vào `main`), tiêu đề `[DT-01] Phân tích khoảng thiếu năng lực theo vị trí mục tiêu hoặc JD`
- [ ] Có: cách chạy, dữ liệu mẫu, OpenAPI (`dt01-openapi.yaml`, `company-openapi.yaml`), request mẫu `DT-01.http`, migration `V1__gap_analysis.sql` và `V2__seed_positions.sql`
- [ ] Bốn ví dụ tính tay khớp kết quả API (test); xem thử không đổi mục tiêu; lỗi 503 không trả điểm 0 giả; tự khai không được dùng
- [ ] Chạy thật toàn luồng `DT-01.http` và điền mục 11
- [ ] Tự chạy `npm run lint` và `npm run build` ở `web/` (CI chỉ chạy `type-check`)
- [ ] Một bạn trong nhóm review trước, mentor duyệt PR
