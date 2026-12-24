# AI-02 · AI góp ý và viết CV từ dữ liệu đã xác thực

| Mục | Giá trị |
| --- | --- |
| Mã task | AI-02 |
| Service | `ai-service` (8088) và `profile-service` (8082) qua `api-gateway` (8080) |
| Frontend | `/candidate/cvs`: nút "AI viết giúp" ở phần Giới thiệu và từng dự án, hộp so sánh 2 cột, "Lịch sử AI viết" |
| Phụ thuộc | HS-04 (CV), AI-01/AI-05 (`AiService`), DN-06 (kỹ năng của JD) |
| OpenAPI | [ai-openapi.yaml](ai-openapi.yaml) (tag `cv`); `PUT /profile/cvs/{id}/texts` ở [HS-04-cv.md](HS-04-cv.md) |
| Request mẫu | [AI-02.http](AI-02.http) |

## 1. Quyết định thiết kế

| Câu hỏi | Quyết định | Lý do |
| --- | --- | --- |
| "Dùng bản này" ghi vào đâu? | Bảng `cv_texts` của riêng CV đó. Hồ sơ và CV khác giữ nguyên | CV (HS-04) đọc nội dung từ hồ sơ dùng chung; bản viết cho vị trí này không được làm sai CV vị trí khác. Đổi lại, sửa hồ sơ thì đoạn đó không tự đổi; nút "Dùng lại nội dung hồ sơ" để quay về |
| Đầu vào của SUMMARY | Kỹ năng **đã xác thực**, thực tập, dự án, học vấn đang bật và được chọn trên CV | Không có kỹ năng tự khai, tên, liên hệ. Mục đã ẩn khỏi CV thì AI không nhắc |
| Đầu vào của PROJECT | Chỉ dữ liệu của chính dự án | Tránh gán kỹ năng học ở nơi khác cho dự án này |
| Viết lại sau khi đã dùng bản AI | Vẫn đọc nội dung gốc của hồ sơ (`profileText`, `profileDetail`) | Nếu lấy bản AI cũ làm đầu vào, chi tiết bịa đã lọt sẽ thành "có trong hồ sơ" |
| Có JD | Prompt chỉ nhấn kỹ năng JD cần mà hồ sơ **có** | Đưa kỹ năng còn thiếu vào prompt là mời mô hình nhận vơ |
| Chọn tin nhắm tới | Một ô ở đầu CV, dùng cho phần Giới thiệu và mọi dự án; nhớ theo từng CV trong `localStorage` | Khỏi chọn lại mỗi lần bấm "AI viết giúp". Đổi trình duyệt thì chọn lại |
| Đối chiếu chống bịa | Chỉ so với hồ sơ, không so với JD | Như trên |
| Cách viết | Dự án 1–4 dòng: động từ + việc + kỹ thuật + vấn đề hoặc kết quả. Giới thiệu 2–3 câu, tối đa 60 từ. Dữ kiện ít thì viết ít (`CvWriteText`) | Rút từ các CV tốt. Ép đủ số câu khi hồ sơ ít dữ kiện là mời mô hình bịa |
| Cảnh báo có chặn không? | Không. Tô vàng, ứng viên tự quyết | Spec yêu cầu cảnh báo |

## 2. Cơ sở dữ liệu

- `ai-service` `V3__ai_drafts.sql`: `ai_drafts(id, user_id, cv_id, section SUMMARY|PROJECT, project_id, target_job_id, input_snapshot JSONB, output, warnings JSONB, status DRAFT|ACCEPTED|DISCARDED, created_at)`.
- `profile-service` `V22__cv_texts.sql`: `cv_texts(cv_id, target_id, content, updated_at)`; `target_id` là id dự án, với phần Giới thiệu là chính `cv_id`.

## 3. Chống bịa (`CvFactChecker`)

Sau khi mô hình trả lời, backend tìm trong `output`:

- **SKILL**: kỹ năng trong danh mục `GET /skills`, hoặc từ không dấu viết hoa giữa câu (Kafka, GitLab), mà hồ sơ không có. So nguyên từ: có JavaScript không có nghĩa là có Java; React, ReactJS, React.js là một.
- **NUMBER**: mọi con số (%, năm, số người) hồ sơ không có. `30%` và `30` là khác nhau.

Giới hạn: không bắt được số viết bằng chữ ("ba năm") và công nghệ ngoài danh mục đứng đầu câu. Từ viết hoa thông thường có thể bị cảnh báo thừa.

## 4. API

| Method | Đường dẫn (qua gateway `/api/v1`) | Ghi chú |
| --- | --- | --- |
| POST | `/cvs/{id}/ai-write` | `{section, projectId?, jobId?}` → 201 bản nháp. Tính 1 lượt AI. 400 / 404 / 429 / 503 |
| GET | `/cvs/{id}/ai-drafts` | Lịch sử, mới nhất trước |
| POST | `/ai-drafts/{id}/accept` | Ghi vào CV. Đã dùng hoặc đã bỏ → 409 |
| POST | `/ai-drafts/{id}/discard` | CV giữ nguyên |

Tất cả: vai trò CANDIDATE, chỉ dữ liệu của mình (của người khác → 404).

## 5. Cách chạy và dữ liệu mẫu

Đặt trong `.env` để mock cố ý chèn chi tiết bịa (bỏ trống thì mock chỉ viết từ hồ sơ):

```
AI_PROVIDER=mock
AI_MOCK_CV_EXTRA=Thành thạo Kubernetes, giảm 45% thời gian triển khai.
```

```bash
docker compose --env-file .env up -d --build
(cd web && npm run dev)   # http://localhost:3000
```

Đăng nhập thử bằng Nguyễn Văn An (`lms-sv-001`), mở Hồ sơ → CV, tạo một CV rồi bấm "AI viết giúp".

Test: `mvn -f server/pom.xml -pl services/ai-service,services/profile-service -am test`; FE: `npx playwright test ai02` (trong `web/`).

## 6. Tiêu chí nghiệm thu

| # | Kịch bản | Cách kiểm |
| --- | --- | --- |
| 1 | `AI_PROVIDER=mock` chạy được | `CvWriteApiTest.mockWritesSummaryAndInventedDetailsAreWarned` |
| 2 | Mock trả "Kubernetes" không có trong hồ sơ → bị cảnh báo | Cùng test trên, `CvFactCheckerTest`; ảnh 1 |
| 3 | Dùng bản này → CV đổi; Bỏ → CV giữ nguyên | `projectDraftUsesOnlyThatProjectAndAcceptWritesItToTheCv`, `discardLeavesTheCvUntouchedAndHistoryKeepsEveryDraft`, `CvApiTest.customTextChangesOnlyThatCvAndCanBeReverted`; ảnh 2 |
| 4 | Lịch sử lưu đủ các bản nháp | `discardLeavesTheCvUntouchedAndHistoryKeepsEveryDraft`; ảnh 4 |

## 7. Ảnh màn hình

![Hộp so sánh, chi tiết bị cảnh báo tô vàng](screenshots/AI-02/01-hop-so-sanh-canh-bao.png)
![CV sau khi dùng bản AI](screenshots/AI-02/02-cv-sau-khi-dung.png)
![AI viết mô tả dự án](screenshots/AI-02/03-du-an.png)
![Lịch sử AI viết](screenshots/AI-02/04-lich-su.png)
