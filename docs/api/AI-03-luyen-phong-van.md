# AI-03 · Luyện phỏng vấn với AI theo JD

| Mục | Giá trị |
| --- | --- |
| Mã task | AI-03 |
| Service | `ai-service` (8088) qua `api-gateway` (8080); đọc JD và điểm kỹ năng ở `company-service` (8085) |
| Frontend | `/candidate/interview-practice` (chọn JD, lịch sử), `/candidate/interview-practice/{id}` (từng câu, kết quả) |
| Phụ thuộc | DN-02 (JD), DN-06 (điểm kỹ năng ứng viên với JD), AI-01/AI-05 (`AiService`) |
| OpenAPI | [ai-openapi.yaml](ai-openapi.yaml) (tag `practice`) |
| Request mẫu | [AI-03.http](AI-03.http) |

## 1. Quyết định thiết kế

| Câu hỏi | Quyết định | Lý do |
| --- | --- | --- |
| Đầu vào sinh câu hỏi | Tiêu đề, cấp độ, mô tả + yêu cầu của JD (`GET /public/jobs/{id}?track=false`, cắt 2000 ký tự) và điểm từng kỹ năng JD của ứng viên (`GET /jobs/{id}/match/me`) | Câu TECH ưu tiên kỹ năng ứng viên còn yếu. `track=false` để luyện không tính lượt xem JD |
| Ép AI trả đúng JSON | Schema ghi trong prompt; backend cắt từ `{` đầu tới `}` cuối (bỏ ```json), parse bằng Jackson rồi kiểm: đúng 5 câu, 3 TECH + 2 BEHAVIOR, câu không trống; chấm: `score` nguyên 0–10, `feedback`/`suggestion` không trống | `AiClient` chỉ nhận một chuỗi prompt, không có JSON mode chung cho 3 hãng |
| Sai định dạng | Hỏi lại đúng 1 lần (tính thêm 1 lượt AI); vẫn sai → 503 `AI_BAD_FORMAT` "AI trả kết quả không đúng định dạng, vui lòng thử lại.", không ghi DB | Theo spec |
| Câu trả lời trống | `@NotBlank` ở DTO → 400 `VALIDATION_ERROR` trước khi vào service | Không gọi AI, không tốn lượt |
| Bấm "Bắt đầu" nhiều lần | Đang có phiên `IN_PROGRESS` với JD đó thì trả lại phiên cũ | Không sinh phiên rác, không tốn lượt |
| Chấm lại một câu | Không: câu đã có điểm → 409 | Mỗi lần chấm tốn 1 lượt AI |
| Chống chèn lệnh qua câu trả lời | Câu trả lời đặt giữa `<<<` `>>>`, prompt dặn bỏ qua yêu cầu nằm trong đó | Câu trả lời là dữ liệu người dùng |
| Lưu phiên | Giữ lại làm lịch sử, không xoá. `practice_questions` có FK `ON DELETE CASCADE` | Tiêu chí "mở lại lịch sử" |
| Transaction | Gọi company-service và AI ngoài transaction; chỉ bước ghi phiên + 5 câu chạy chung một `TransactionTemplate` | Không giữ kết nối DB khi chờ AI |

Một phiên tốn 7 lượt AI: 1 sinh câu, 5 chấm, 1 tóm tắt (cộng thêm lượt hỏi lại nếu AI trả sai). Hạn mức mặc định 30 lượt/ngày, dùng chung mọi tính năng AI (AI-04, AI-05).

Phiên luyện cũng chạy được trong khung chat của trợ lý: xem [AI-04](AI-04-tro-ly-ai.md).

## 2. Cơ sở dữ liệu (`V4__interview_practices.sql`)

- `interview_practices(id, user_id, job_id, job_title, status IN_PROGRESS|DONE, overall_score NUMERIC(3,1), summary, created_at)`. `job_title` chép lại để danh sách lịch sử không phải gọi company-service.
- `practice_questions(id, practice_id, q_order, question, type TECH|BEHAVIOR, answer, score 0–10, feedback, suggestion)`; `UNIQUE(practice_id, q_order)`.

## 3. API

| Method | Đường dẫn (qua gateway `/api/v1`) | Ghi chú |
| --- | --- | --- |
| POST | `/me/interview-practices` | `{jobId}` → 201 phiên + 5 câu (TECH trước). 404 / 429 / 503 |
| POST | `/me/interview-practices/{id}/questions/{qid}/answer` | `{answer}` → câu đã chấm. Trống → 400; đã chấm hoặc phiên DONE → 409 |
| POST | `/me/interview-practices/{id}/finish` | Còn câu chưa trả lời → 400. Trung bình làm tròn 1 chữ số; tóm tắt 2 dòng "Điểm mạnh / Điểm yếu" |
| GET | `/me/interview-practices` | Lịch sử, mới nhất trước, `questions` rỗng |
| GET | `/me/interview-practices/{id}` | Đủ câu hỏi, câu trả lời, điểm, nhận xét |

Tất cả: vai trò CANDIDATE, chỉ dữ liệu của mình (của người khác → 404).

## 4. Cách chạy và dữ liệu mẫu

`.env` để mặc định `AI_PROVIDER=mock`. Mock không gọi mạng:

- Sinh câu: 3 câu TECH lấy lần lượt kỹ năng của JD, 2 câu BEHAVIOR cố định, đều có tiền tố `[Mock]`.
- Chấm: `3 + số từ / 8`, tối đa 10, nên câu trả lời càng dài điểm càng cao (để demo thấy điểm thay đổi).
- Tóm tắt: so điểm trung bình phần TECH và BEHAVIOR.

```bash
docker compose --env-file .env up -d --build
(cd web && npm run dev)   # http://localhost:3000
```

Đăng nhập thử bằng Nguyễn Văn An (`lms-sv-001`), mở menu Phát triển → Luyện phỏng vấn, chọn một tin đang tuyển (dữ liệu mẫu của DN-02) rồi bấm "Bắt đầu luyện".

Dùng AI thật: vào Quản trị → Cấu hình AI (AI-05) đổi provider, đặt khoá trong `AI_OPENAI_API_KEY` / `AI_GEMINI_API_KEY` / `AI_CLAUDE_API_KEY`. Nên tăng `maxTokens` lên khoảng 1000 vì câu hỏi và gợi ý tiếng Việt khá dài.

Test: `mvn -f server/pom.xml -pl services/ai-service -am test`; FE: `npx playwright test ai03` (trong `web/`).

## 5. Tiêu chí nghiệm thu

| # | Kịch bản | Cách kiểm |
| --- | --- | --- |
| 1 | `AI_PROVIDER=mock` chạy được đủ 5 câu | `InterviewPracticeApiTest.mockRunsAllFiveQuestionsAndHistoryKeepsEverything`; e2e `answers 5 questions one by one…` |
| 2 | Câu trả lời trống → 400, không gọi AI | `blankAnswerIs400AndDoesNotCallAi` (kiểm `AiClient.complete` không được gọi); e2e nút Gửi bị khoá |
| 3 | AI trả sai định dạng → thử lại; vẫn sai → báo lỗi thân thiện | `badJsonRetriesOnceThenFriendlyErrorAndSavesNothing`, `badJsonOnceThenValidJsonSucceeds`, `gradeWithBadJsonRetriesThenErrorAndQuestionStaysUnanswered`, `PracticeTextTest`; e2e `bad AI format…` |
| 4 | Mở lại lịch sử xem được đủ câu hỏi, câu trả lời, điểm | Test 1 (GET chi tiết sau khi kết thúc); e2e quay lại danh sách |
| 5 | OpenAPI cập nhật endpoint mới | [ai-openapi.yaml](ai-openapi.yaml), Swagger UI `/api/docs` → ai-service |

## 6. Ảnh màn hình

Chưa có. Chụp sau khi chạy đủ stack và lưu vào `screenshots/AI-03/`: chọn JD, đang trả lời, điểm + nhận xét một câu, trang kết quả, lịch sử.
