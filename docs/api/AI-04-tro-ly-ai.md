# AI-04 · Giao diện trợ lý: hỏi đáp nghề nghiệp, luyện phỏng vấn

| Mục | Giá trị |
| --- | --- |
| Mã task | AI-04 |
| Service | `ai-service` (8088) qua `api-gateway` (8080); đọc điểm kỹ năng ở `profile-service` (8082), JD ở `company-service` (8085) |
| Frontend | `/candidate/assistant` (hỏi đáp), `/candidate/assistant?tab=interview` (luyện phỏng vấn); `&chat={id}` là hội thoại đang mở |
| Phụ thuộc | AI-03 (phiên luyện phỏng vấn), AI-05 (`AiService`: che dữ liệu, hạn mức, nhật ký) |
| OpenAPI | [ai-openapi.yaml](ai-openapi.yaml) (tag `assistant`) |
| Request mẫu | [AI-04.http](AI-04.http) |

## 1. Quyết định thiết kế

| Câu hỏi | Quyết định | Lý do |
| --- | --- | --- |
| Hạn mức 30 lượt/ngày tính cho gì | Chung cho mọi tính năng AI, dùng `ai_usage` của AI-05. `V5` hạ mặc định 50 → 30, chỉ khi quản trị chưa từng lưu cấu hình | Đề ghi `ai_usage` dùng chung và hạn mức đọc từ cấu hình AI-05 |
| Giờ có lượt mới | 429 kèm `errors.resetAt` (ISO 8601, UTC) và câu "Lượt mới có từ 00:00 ngày dd/MM/yyyy."; `GET /ai/status` thêm `resetAt` | Giao diện hiện số lượt còn lại trước cả khi gửi |
| Trả lời dần | SSE trên chính `POST …/messages`. Đủ 3 hãng OpenAI, Gemini, Claude và mock | Đề khuyến khích SSE |
| Lỗi khi stream | Trước chữ đầu tiên: mã HTTP và `{code, message}` như API thường. Sau đó: event `error` | Không trả 200 cho lỗi khi còn đổi được mã |
| Dừng | Trình duyệt ngắt kết nối; máy chủ ngắt mô hình, lưu phần đã gửi, `ai_logs` ghi OK kèm ghi chú. Vẫn tính 1 lượt | Mô hình đã chạy và đã tốn token |
| AI lỗi ở CAREER | Không lưu cả câu hỏi lẫn câu trả lời; giao diện giữ lại nội dung để gửi lại | Gửi lại không bị lặp tin |
| Ngữ cảnh gửi mô hình | Quy tắc hệ thống, tên kỹ năng + điểm (`GET /profiles/me/skills`), 10 tin gần nhất, câu hỏi mới. Không có tên, email, điện thoại; `PiiMasker` che thêm | Theo đề |
| Chống viết đè quy tắc | Quy tắc gửi ở vai `system` riêng của từng hãng, không ghép chung với lời người dùng | Người dùng không tự xưng là hệ thống được |
| Luyện phỏng vấn | Hội thoại INTERVIEW gắn một phiên AI-03 (`practice_id`); tin nhắn dựng lại từ `practice_questions`, không lưu hai nơi | Phiên luyện cũng mở được ở trang Luyện phỏng vấn, điểm không lệch |
| Luyện lại từ đầu | Chỉ buổi chưa kết thúc: giữ hội thoại, sinh 5 câu mới xong mới xoá câu, câu trả lời và điểm cũ. Có hỏi xác nhận | AI lỗi hoặc hết lượt thì không mất bài cũ; buổi đã xong vẫn là lịch sử |
| Gửi trùng câu trả lời | Client gửi `questionId` của câu đang trả lời; không khớp → 409 | Gửi lại do mất mạng không bị chấm nhầm cho câu sau |
| Tổng kết lỗi hoặc hết lượt | Điểm câu 5 vẫn lưu; giao diện hiện nút "Xem tổng kết", gọi `POST /me/interview-practices/{id}/finish` | Không mất công người luyện |
| Markdown | `react-markdown`, không chạy HTML thô, bỏ ảnh, liên kết mở tab mới | Nội dung do mô hình viết là dữ liệu không tin cậy |

## 2. Cơ sở dữ liệu (`V5__chat.sql`)

- `chat_conversations(id, user_id, title, mode CAREER|INTERVIEW, job_id, practice_id UNIQUE, created_at)`. `job_id` và `practice_id` chỉ có ở INTERVIEW (ràng buộc CHECK).
- `chat_messages(id, conversation_id, role USER|ASSISTANT, content, tokens, created_at)`, chỉ chứa tin CAREER. `id` tăng dần là thứ tự tin.

## 3. API

| Method | Đường dẫn (qua gateway `/api/v1`) | Ghi chú |
| --- | --- | --- |
| POST | `/me/conversations` | `{mode, jobId?}` → 201. INTERVIEW bắt buộc `jobId`, tốn 1 lượt sinh câu hỏi; đang luyện dở JD đó thì trả hội thoại cũ |
| POST | `/me/conversations/{id}/restart` | Luyện lại buổi INTERVIEW chưa kết thúc, tốn 1 lượt. CAREER → 400, đã kết thúc → 409 |
| GET | `/me/conversations` | Mới nhất trước |
| GET | `/me/conversations/{id}/messages` | Cũ trước |
| POST | `/me/conversations/{id}/messages` | `{content ≤ 4000 ký tự, questionId?}` → `text/event-stream` |

Tất cả: vai trò CANDIDATE, chỉ dữ liệu của mình (của người khác → 404).

```text
event: delta
data: {"text":"Bạn nên "}

event: done
data: {"id":"12","role":"ASSISTANT","content":"Bạn nên học…","tokens":120,"createdAt":"…","questionId":null}

event: error
data: {"code":"AI_UNAVAILABLE","message":"…"}
```

## 4. Cách chạy và dữ liệu mẫu

`.env` để mặc định `AI_PROVIDER=mock`.

```bash
docker compose --env-file .env up -d --build
(cd web && npm ci && npm run dev)   # http://localhost:3000
```

Đăng nhập thử bằng Nguyễn Văn An (`lms-sv-001`) hoặc Trần Thị Bình (`lms-sv-002`), mở menu Phát triển → Trợ lý AI.

Mock trả lời theo từ khoá của câu hỏi cuối: câu về nghề nghiệp, học tập, tuyển dụng thì gợi ý theo điểm kỹ năng của hồ sơ mẫu; câu khác thì từ chối. Không cần seed thêm.

Biến môi trường `AI_CHAT_TIMEOUT_SECONDS` (mặc định 60): thời gian tối đa của một câu trả lời khi chạy service trực tiếp.

Dùng AI thật: đổi provider ở Quản trị → Cấu hình AI. Nên tăng `maxTokens` (mặc định 300) lên khoảng 1000, nếu không câu trả lời dài bị cắt.

Test: `mvn -f server/pom.xml -pl services/ai-service,api-gateway -am test`; FE: `npx playwright test ai04 ai03` (trong `web/`).

## 5. Tiêu chí nghiệm thu

| # | Kịch bản | Cách kiểm |
| --- | --- | --- |
| 1 | `AI_PROVIDER=mock` chạy được | `ChatApiTest.answerIsStreamedSavedAndStillThereAfterReload`, `interviewAsksGradesAndSummarizesInsideTheChat` |
| 2 | Tin thứ 31 trong ngày → báo hết lượt kèm giờ có lượt mới | `thirtyFirstMessageOfTheDayIs429WithResetTime`; e2e `out of quota…`; ảnh 06 |
| 3 | Tải lại trang vẫn còn hội thoại | e2e `…keeps the conversation after reload` |
| 4 | Hỏi ngoài phạm vi → từ chối lịch sự | `offTopicIsRefusedEvenAfterCareerQuestions` (mock); ảnh 03 |
| 5 | Ứng viên khác mở hội thoại của candidate1 → 404 | `otherCandidatesGet404AndOtherRolesGet403`; e2e `another person's conversation…` |
| 6 | OpenAPI cập nhật | [ai-openapi.yaml](ai-openapi.yaml), Swagger UI `/api/docs` → ai-service |

## 6. Chưa kiểm với AI thật

Nhóm chưa có khoá API nên hai phần sau chỉ kiểm bằng mock và máy chủ giả (`HttpAiClientTest`):

- Mô hình thật có từ chối câu ngoài phạm vi theo prompt hệ thống hay không. Mock từ chối theo từ khoá, không chứng minh được điều này.
- Định dạng stream của OpenAI, Gemini, Claude khi gọi thật.

## 7. Ảnh màn hình

![Câu gợi ý](screenshots/AI-04/01-goi-y.png)
![Đang trả lời, nút Dừng](screenshots/AI-04/02-dang-tra-loi.png)
![Markdown và từ chối câu ngoài phạm vi](screenshots/AI-04/03-markdown-va-tu-choi.png)
![Chọn JD để luyện](screenshots/AI-04/04-chon-jd.png)
![Tổng kết buổi luyện](screenshots/AI-04/05-phong-van-tong-ket.png)
![Hết lượt](screenshots/AI-04/06-het-luot.png)
![Tablet](screenshots/AI-04/07-tablet.png)
![Mobile](screenshots/AI-04/08-mobile.png)
