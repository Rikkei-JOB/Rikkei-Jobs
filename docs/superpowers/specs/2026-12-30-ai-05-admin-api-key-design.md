# AI-05: quản trị tự nhập nhà cung cấp AI và API key

## Mục đích
Quản trị đổi nhà cung cấp, model và API key ngay ở màn "Cấu hình AI", không sửa code, biến môi trường hay khởi động lại.

## Thiết kế đã duyệt (30/12/2026)
- Một cấu hình duy nhất, đổi thì nhập đè. Bốn ô: nhà cung cấp (tự gõ, có gợi ý), địa chỉ API, model, API key.
- Dạng API suy ra từ tên miền. Hãng ngoài OpenAI, Gemini, Claude phải tương thích OpenAI.
- Hỏi thử nhà cung cấp trước khi lưu; sai địa chỉ, model hoặc key thì báo lỗi, không lưu.
- Key mã hoá AES-256-GCM trong `ai.ai_config`, khoá mã hoá ở `AI_KEY_ENCRYPTION_KEY`. API chỉ trả 4 ký tự cuối. Bỏ các biến `AI_API_KEY`, `AI_*_API_KEY`.
- Địa chỉ API chỉ nhận https, chặn mạng nội bộ; đổi địa chỉ thì phải nhập key mới.

## Các cách đã cân nhắc
1. Một cấu hình tự nhập. **Đã chọn**: mỗi lúc chỉ dùng một API.
2. Danh sách nhiều kết nối, bấm chọn cái đang dùng: linh hoạt hơn nhưng không cần.
3. Danh sách hãng cố định: thêm hãng phải sửa code.

## Ngoài phạm vi
Lưu nhiều kết nối, tự chuyển khi lỗi, xoay khoá mã hoá (đổi khoá thì nhập lại API key).
