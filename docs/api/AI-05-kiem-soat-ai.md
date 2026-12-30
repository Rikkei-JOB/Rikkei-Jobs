# AI-05 · Kiểm soát AI: che dữ liệu cá nhân, giới hạn lượt, nhật ký

| Mục | Giá trị |
| --- | --- |
| Mã task | AI-05 |
| Service | `ai-service` (8088) qua `api-gateway` (8080) |
| Frontend | `/admin/ai-config` (Cấu hình AI), `/admin/ai-logs` (Nhật ký AI); khối AI-01 ở trang chủ ứng viên báo "AI đang tạm tắt" |
| Phụ thuộc | AI-01 (`AiService` chung). AI-02..04 gọi AI qua `AiService` là có sẵn che dữ liệu, hạn mức, nhật ký |
| OpenAPI | [ai-openapi.yaml](ai-openapi.yaml) (tag `admin`, `status`) |
| Request mẫu | [AI-05.http](AI-05.http) |

## 1. Quyết định thiết kế

Spec để ngỏ một số điểm. Nhóm chốt như sau:

| Câu hỏi | Quyết định | Lý do |
| --- | --- | --- |
| 1 "lượt" là gì? | 1 lần gọi mô hình. Lượt lấy từ cache 24 giờ của AI-01 không tính. Lượt bị chặn không tính | Khớp 1:1 với dòng `ai_logs` status OK/ERROR, dễ đối soát. AI-01 dùng tối đa 5 lượt mỗi lần làm mới |
| Ngày tính hạn mức | Theo giờ `Asia/Ho_Chi_Minh` | Người dùng ở Việt Nam, qua 0 giờ là có lượt mới |
| Che dữ liệu ở đâu | Trước khi gửi mô hình. Mô hình, `ai_logs` và log ứng dụng chỉ thấy bản đã che. Phản hồi cũng được che khi lưu | Spec "che trước khi gửi mô hình"; log ứng dụng trước đây in prompt gốc |
| Hết lượt | Tính năng mà AI là toàn bộ kết quả (AI-02..04, thử prompt): `429 RATE_LIMITED`, `errors.resetAt` là lúc có lượt mới. AI-01: vẫn trả danh sách, JD hết lượt dùng câu mặc định | Danh sách việc làm vẫn có ích khi không có AI; không nên làm hỏng cả trang |
| AI tắt | AI-02..04, thử prompt: `503 AI_DISABLED`, message `AI đang tạm tắt, vui lòng thử lại sau.`. AI-01: danh sách + câu mặc định, FE hiện thông báo tạm tắt (đọc `GET /ai/status`) | Quy ước nhóm: lỗi không trả 200; 503 = tạm thời không phục vụ. Không bao giờ 500 |
| Mô hình lỗi / quá hạn | AI-02..04: `503 AI_UNAVAILABLE`. AI-01: câu mặc định như trước | Giữ hành vi AI-01 |
| Tắt AI có ghi log không | Có: `BLOCKED`, `error_message = "AI đang tắt"`. Vượt hạn mức: `BLOCKED`, `"Vượt hạn mức N lượt/ngày"` | Hai lý do cùng là BLOCKED, cột `error_message` phân biệt |
| `ai_config` | Một dòng duy nhất `id = 1`. Lần đọc đầu tạo từ `AI_PROVIDER`/`AI_MODEL`, nhiệt độ 0.7, 300 token, 30 lượt/ngày (AI-04 hạ từ 50), bật | Cấu hình cũ (trước AI-05) chạy y nguyên |
| Cache cấu hình | Không cache: đọc DB mỗi lần gọi (1 truy vấn theo khoá chính) | Đổi là có hiệu lực ngay cho mọi instance, không cần xoá cache |
| Nhà cung cấp | Quản trị tự gõ tên và địa chỉ API, chỉ có **một** cấu hình, đổi thì nhập đè. Dạng API suy ra từ tên miền: OpenAI, Gemini, Claude dùng dạng riêng; hãng khác (`CUSTOM`) dùng dạng tương thích OpenAI. Gõ "Mock" thì không gọi mạng. Màn hình nhận ra hãng theo phần đầu API key rồi điền sẵn tên, địa chỉ, model | Thêm hãng mới không cần sửa code |
| Địa chỉ API | Chỉ nhận `https`, chặn mạng nội bộ, không theo chuyển hướng. Đổi địa chỉ thì phải nhập key mới | Địa chỉ này nhận cả key lẫn nội dung gửi AI và do máy chủ gọi |
| API key | Lưu ở `ai_config.key_encrypted`, mã hoá AES-256-GCM bằng `AI_KEY_ENCRYPTION_KEY` (32 byte base64). API chỉ trả 4 ký tự cuối. Thiếu khoá mã hoá thì không lưu được key; đổi khoá thì phải nhập lại key | Đổi key không cần khởi động lại; lộ DB hoặc bản sao lưu không lộ key. Thay quyết định cũ "không lưu DB" từ 30/12/2026 |
| Kiểm tra trước khi lưu | Bật AI, đổi địa chỉ, model hoặc key thì hỏi thử nhà cung cấp một câu ngắn. Sai → 400, không kết nối được → 503, đều không lưu. Tắt AI hoặc chỉ đổi hạn mức thì không hỏi. Không tính lượt, không ghi `ai_logs` | Gõ sai là mọi tính năng AI lỗi; nhà cung cấp sập vẫn phải tắt được AI |
| `daily_limit_per_user` | 1–10000. Muốn chặn hết thì tắt AI | Tránh nghĩa mập mờ của 0 |
| ADMIN có bị tính lượt | Có, như mọi tài khoản | Đơn giản, dùng chính màn thử prompt để kiểm hạn mức |
| Thêm `feature = TEST` | Có, cho nút "Thử prompt" của quản trị | Cần một chỗ gửi prompt tự do để kiểm che dữ liệu (prompt AI-01 không có dữ liệu cá nhân) |
| Tên cột ngày ở `ai_usage` | `usage_date` (spec ghi `date`) | `date` là từ khoá SQL |

## 2. Cơ sở dữ liệu

Migration `V2__ai_control.sql`, schema `ai`:

- `ai_config(id=1, provider, model, temperature NUMERIC(3,2) 0–2, max_tokens 1–8192, daily_limit_per_user 1–10000, enabled, updated_by, updated_at)`
- `ai_logs(id, user_id, feature RECOMMEND|CV|PRACTICE|CHAT|TEST, provider, model, prompt_masked, response, tokens_in, tokens_out, latency_ms, status OK|ERROR|BLOCKED, error_message, created_at)`. Chỉ mục `(created_at)`, `(user_id, created_at)`
- `ai_usage(user_id, usage_date, count)`, khoá chính `(user_id, usage_date)`. Tăng bằng câu SQL nguyên tử: `INSERT … ON CONFLICT DO NOTHING` rồi `UPDATE … SET count = count + 1 WHERE count < :limit`, nên hai lời gọi đồng thời không cùng lọt qua hạn mức

Migration `V7__ai_custom_provider.sql`: thêm `provider_name`, `base_url`, `key_encrypted`, `key_last4` vào `ai_config`, bỏ bảng `ai_api_keys` của V6 (chuyển key của provider đang dùng sang). `ai_logs.provider` ghi tên quản trị đặt.

## 3. Luồng một lần gọi (`AiService`)

1. Đọc `ai_config`.
2. Che prompt bằng `PiiMasker`: email → `[EMAIL]`, CCCD 12 số → `[ID]`, số điện thoại VN (`0…`, `84…`, `+84…`, cho phép dấu cách/chấm/gạch) → `[PHONE]`.
3. `enabled = false` → ghi `BLOCKED`, dừng.
4. Hết lượt → ghi `BLOCKED`, dừng.
5. Gọi mô hình với **prompt đã che**, model/nhiệt độ/max token của `ai_config`, chờ tối đa `AI_TIMEOUT_SECONDS`.
6. Ghi `OK` (kèm token, độ trễ) hoặc `ERROR` (kèm lý do). Ghi log hỏng không làm hỏng tính năng.

Ba cách gọi cho tính năng:

- `completeAsync(userId, feature, prompt)` → `Optional<String>`, không bao giờ ném lỗi (AI-01).
- `call(userId, feature, prompt)` → `AiResult`, không OK thì ném `AiBlockedException` (429 / 503). Dùng cho AI-02, AI-03.
- `stream(userId, feature, prompt, onDelta)` → trả lời dần, cùng các bước che, hạn mức, nhật ký; thời gian tối đa `AI_CHAT_TIMEOUT_SECONDS`. Dùng cho AI-04.

## 4. API

| Method | Đường dẫn (qua gateway `/api/v1`) | Vai trò | Ghi chú |
| --- | --- | --- | --- |
| GET | `/admin/ai-config` | ADMIN | Cấu hình + `keyStorageReady`, `keyLast4` |
| PUT | `/admin/ai-config` | ADMIN | Body `{providerName, baseUrl, model, apiKey, temperature, maxTokens, dailyLimitPerUser, enabled}`. `apiKey` trống thì giữ key cũ nếu `baseUrl` không đổi. `providerName: "Mock"` thì không cần `baseUrl`, `model`, `apiKey`. Sai → 400; 503 như mục 1 |
| POST | `/admin/ai-config/test-prompt` | ADMIN | `{prompt}` → `{maskedPrompt, response}`. 429 / 503 như mục 1 |
| GET | `/admin/ai-logs?feature=&userId=&status=&from=&to=&page=1&size=20` | ADMIN | `{items, total, page, size}`, mới nhất trước. `from`/`to` là ngày `yyyy-MM-dd`, gồm cả hai đầu |
| GET | `/admin/ai-usage/summary?from=&to=` | ADMIN | `{from, to, total, byDay[], byFeature[]}`. Mặc định 14 ngày, tối đa 92 ngày |
| GET | `/ai/status` | Mọi vai trò đã đăng nhập | `{enabled, message, dailyLimit, usedToday, remainingToday, resetAt}` |

Không phải ADMIN → `403 FORBIDDEN`. Thiếu token → `401`.

## 5. Cách chạy

```bash
docker compose --env-file .env up -d --build ai-service api-gateway
(cd web && npm run dev)   # http://localhost:3000
```

Đăng nhập `admin1@rikkeijobs.test` / `Test@123`, menu "Trợ lý AI" → "Cấu hình AI", "Nhật ký AI".

Test: `mvn -f server/pom.xml -pl services/ai-service -am test` (`PiiMaskerTest` 19 chuỗi, `AiControlApiTest` 9 kịch bản, AI-01 giữ nguyên).

## 6. Dữ liệu mẫu

Không cần seed: dòng `ai_config` tự tạo lần đầu. Dữ liệu nhật ký có được bằng cách mở trang chủ với `lms-sv-001` (5 lượt RECOMMEND) và bấm "Gửi thử" ở màn Cấu hình AI (prompt mẫu có sẵn email và số điện thoại).

## 7. Tiêu chí nghiệm thu

| # | Kịch bản | Cách kiểm | Kết quả |
| --- | --- | --- | --- |
| 1 | Prompt chứa `a@b.com, 0912345678` | `personalDataIsMaskedBeforeModelAndInLog`; màn Cấu hình AI → Gửi thử → Nhật ký AI | Mô hình và log chỉ thấy `[EMAIL], [PHONE]` |
| 2 | Hạn mức 2 → lượt thứ 3 bị chặn | `thirdCallOverLimitOfTwoIsBlockedAndLogged`; đặt hạn mức 2, Gửi thử 3 lần | Lần 3: 429 `RATE_LIMITED`; log `BLOCKED` "Vượt hạn mức 2 lượt/ngày" |
| 3 | Tắt AI | `disabledAiSaysTemporarilyOffWithout500`; tắt ở màn cấu hình, mở trang chủ ứng viên | Thử prompt: 503 `AI_DISABLED` "AI đang tạm tắt…"; AI-01 vẫn 200, có thông báo tạm tắt |
| 4 | Unit test che dữ liệu | `PiiMaskerTest` | 12 chuỗi cần che + 6 chuỗi không được che + null/rỗng |
| 5 | Không phải ADMIN | `nonAdminIs403` | 403 với CANDIDATE, HR, MENTOR, STAFF |
| 6 | Đổi cấu hình không cần khởi động lại | `configChangeAppliesToNextCallWithoutRestart` | Lần gọi kế tiếp dùng model/nhiệt độ/max token mới |
| 7 | Mô hình lỗi | `modelErrorIsLoggedAsError` | 503 `AI_UNAVAILABLE`, log `ERROR` kèm lý do |
| 8 | Tự nhập nhà cung cấp và API key | `AiProviderConfigApiTest`, `AiBaseUrlTest`, `web/e2e/ai05-api-key.spec.ts` | Sai thì không lưu; key lưu mã hoá, không trả về, không gửi sang địa chỉ khác |

## 8. Ảnh màn hình

![Cấu hình AI](screenshots/AI-05/01-cau-hinh-ai.png)
![Nhật ký AI](screenshots/AI-05/02-nhat-ky-ai.png)
