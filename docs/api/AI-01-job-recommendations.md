# AI-01 · Gợi ý vị trí phù hợp từ hồ sơ năng lực

| Mục | Giá trị |
| --- | --- |
| Mã task | AI-01 |
| Service | `ai-service` (8088) qua `api-gateway` (8080); gọi `company-service` (8085) `GET /jobs/matches/me` |
| Frontend | Trang chủ `/` khi đăng nhập CANDIDATE: khối "Việc làm phù hợp với bạn" (`JobRecommendations`) |
| Phụ thuộc | DN-06 (điểm khớp, `MatchServiceImpl`), DN-04 / UI-01 (trang chi tiết JD `/jobs/{id}`) |
| OpenAPI | [ai-openapi.yaml](ai-openapi.yaml) (`/me/job-recommendations`), [company-openapi.yaml](company-openapi.yaml) (`/jobs/matches/me`) |
| Request mẫu | [AI-01.http](AI-01.http) |

## 1. Quy ước AI chung

- Biến `AI_PROVIDER` = `openai` | `gemini` | `claude` | `mock` (mặc định `mock`). `mock` không gọi mạng, không cần khoá: `MockAiClient` ghép câu từ điểm khớp và kỹ năng đạt/thiếu trong prompt, gắn `[Mock]`, ví dụ `[Mock] Vị trí này khá phù hợp với bạn (khớp 83%). Điểm mạnh: Java, Spring Boot, Git. Cần bổ sung: SQL, Docker.` Prompt không đúng mẫu thì trả câu cố định `MockAiClient.RESPONSE`.
- API key của provider: nhập ở Quản trị → Cấu hình AI (xem [AI-05](AI-05-kiem-soat-ai.md)). `AI_MODEL`: trống thì dùng `gpt-6-luna` / `gemini-3.1-flash-lite` / `claude-haiku-5-5`.
- `AI_TIMEOUT_SECONDS` (mặc định 10): quá thời gian thì bỏ kết quả, dùng câu mặc định.
- **Mọi lời gọi AI đi qua `AiService`** (`ai-service/.../service/AiService.java`), không gọi thẳng `AiClient`. AI-01 dùng `completeAsync(userId, RECOMMEND, prompt)`, không bao giờ ném lỗi: AI lỗi, quá hạn, AI tắt hoặc hết lượt thì trả `Optional.empty()` và dùng câu mặc định. Che dữ liệu, hạn mức, nhật ký: xem [AI-05](AI-05-kiem-soat-ai.md).
- Thiếu khoá hoặc sai khoá không chặn service khởi động; mọi lời gọi lỗi và tính năng dùng câu mặc định.

## 2. Cơ sở dữ liệu

Migration `ai-service` `V1__job_recommendations.sql`, schema `ai` (`AI_DB_SCHEMA`), bảng `job_recommendations`, khoá chính `(user_id, job_id)`:

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| `user_id`, `job_id` | UUID | Không có khoá ngoại chéo service |
| `score` | INTEGER 0–100 | Điểm khớp lúc tạo |
| `explanation` | TEXT | ≤ 60 từ |
| `ai_generated` | BOOLEAN | `false` = câu mặc định |
| `fingerprint` | VARCHAR(64) | Băm kỹ năng JD + điểm đã xác thực (company-service trả về) |
| `created_at` | TIMESTAMPTZ | Hết hạn sau 24 giờ (`AI_RECOMMENDATION_TTL_HOURS`) |

## 3. Luồng `GET /me/job-recommendations?limit=10&refresh=false`

1. ai-service gọi company-service `GET /jobs/matches/me?limit=` (chuyển tiếp token ứng viên). company-service lấy JD đang hiện với ứng viên (APPROVED, còn hạn, công ty ACTIVE), tính điểm bằng `MatchServiceImpl` (dùng lại `match_scores`), xếp `score` giảm dần (bằng điểm thì JD mới hơn trước), trả kèm `fingerprint`.
2. Với mỗi JD, dùng lại dòng đã lưu khi: chưa quá 24 giờ, `fingerprint` khớp, `refresh=false`, và (dòng do AI viết hoặc JD ngoài top 5).
3. Top 5 còn lại: gọi `AiService` **song song**, mỗi lời gọi chờ tối đa 10 giây. JD hạng 6 trở đi luôn dùng câu mặc định.
4. Lưu các dòng mới vào `job_recommendations`, trả danh sách đúng thứ tự điểm khớp.

**Prompt** chỉ có điểm khớp, tên kỹ năng, điểm đã xác thực của ứng viên và mức yêu cầu của JD. Không có tên, email, phone, id ứng viên, tên JD hay tên công ty. Prompt (đã che dữ liệu cá nhân, AI-05) được ghi log mức INFO (`AI prompt [provider=..., feature=RECOMMEND]: ...`) và vào bảng `ai_logs`. Ví dụ:

```
Bạn là trợ lý nghề nghiệp. Viết cho ứng viên một đoạn tiếng Việt, tối đa 60 từ, ...
Điểm khớp: 78/100.
Kỹ năng đã đạt (điểm ứng viên/mức yêu cầu): Java 82/80 (bắt buộc); Spring Boot 80/70 (bắt buộc); Git 90/60.
Kỹ năng chưa đạt (điểm ứng viên/mức yêu cầu): SQL 81/90 (bắt buộc); Docker 0/50; Giao tiếp 0/60.
```

**Câu mặc định** (AI lỗi, quá hạn, hoặc ngoài top 5): `Bạn đạt 3/6 kỹ năng JD yêu cầu (Java, Spring Boot, Git). Còn thiếu hoặc chưa đủ mức: SQL, Docker, Giao tiếp.`

Câu mặc định của top 5 (do AI lỗi) không được giữ: lần gọi sau thử AI lại, để sửa khoá xong là có lời giải thích ngay.

## 4. Cách chạy

Nhanh nhất: Docker Compose ở gốc repo (đã có `AI_PROVIDER=mock` mặc định).

```bash
cp .env.example .env            # nếu chưa có; AI_PROVIDER=mock
docker compose --env-file .env up -d --build
(cd web && npm ci && npm run dev)   # http://localhost:3000
```

Đăng nhập ứng viên `lms-sv-001` (tab "Qua LMS"), mở trang chủ `/`: khối "Việc làm phù hợp với bạn" nằm trên "Việc làm nổi bật".

Thử provider thật: đặt `AI_KEY_ENCRYPTION_KEY` trong `.env` (`openssl rand -base64 32`), chạy lại `docker compose --env-file .env up -d ai-service`, rồi vào Quản trị → Cấu hình AI nhập nhà cung cấp, model và API key. Sai khoá thì danh sách vẫn hiện, lời giải thích là câu mặc định, không có nhãn "Do AI tạo".

Chạy tay từng service: như [DN-06 mục 5](DN-06-job-match.md#5-cách-chạy), thêm `mvn -f server/services/ai-service/pom.xml spring-boot:run` (:8088, cần Postgres; đọc `COMPANY_SERVICE_URL`, mặc định `http://localhost:8085`).

Test: `mvn -f server/pom.xml -pl services/ai-service,services/company-service -am test`.

## 5. Dữ liệu mẫu

Dùng dữ liệu của DN-06 (JD6, JD7 của Công ty A seed bởi `DevDataSeeder`; điểm kỹ năng của C1–C3 từ profile-service với `PROFILE_DEMO_DATA_ENABLED=true`). Với C1 (`lms-sv-001`), thứ tự mong đợi: JD7 (100%) trước JD6 (78%), rồi các JD khác của dữ liệu dev theo điểm giảm dần.

## 6. Tiêu chí nghiệm thu

| # | Kịch bản | Cách kiểm | Kết quả |
| --- | --- | --- | --- |
| 1 | `AI_PROVIDER=mock` chạy đủ luồng | `JobRecommendationApiTest.mockProviderRunsFullFlowInMatchOrder`; trang chủ ứng viên | Top 5 có nhãn "Do AI tạo" và câu `[Mock] …` riêng cho từng JD |
| 2 | Thứ tự đúng điểm khớp | Test trên + `JobMatchApiTest.topMatchesSortedByScoreAndOnlyVisibleJobs` | `score` giảm dần; JD nháp, hết hạn, công ty khoá bị loại |
| 3 | Prompt trong log không có tên, email, phone | `promptHasOnlySkillDataNoPersonalInfo`; `docker compose logs ai-service \| grep "AI prompt"` | Chỉ có tên kỹ năng và điểm |
| 4 | AI lỗi (sai khoá) vẫn có danh sách | `aiErrorStillReturnsListWithDefaultSentence`, `aiSlowerThanTimeoutFallsBack` | Câu mặc định, `aiGenerated=false` |
| 5 | Gọi lại trong 24 giờ không gọi AI thêm | `secondCallWithin24hDoesNotCallAiAgain`; log chỉ có 5 dòng `AI prompt` sau 2 lần mở trang | AI được gọi đúng 5 lần |
| 6 | Hồ sơ hoặc JD đổi thì tính lại | `changedProfileOrJobRecomputesOnlyThatJob`, `topMatchesFingerprintChangesWhenVerifiedScoreChanges` | Chỉ JD có `fingerprint` đổi gọi AI lại |

## 7. Ảnh màn hình

![Việc làm phù hợp với bạn](screenshots/AI-01/01-viec-lam-phu-hop.jpg)
