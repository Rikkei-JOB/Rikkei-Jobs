package com.rikkei.jobs.ai.client;

import java.util.function.Consumer;

/**
 * Một lần gọi mô hình: prompt vào, văn bản ra. Lỗi thì ném exception. Chỉ AiService được gọi interface này;
 * AiService lo che dữ liệu, hạn mức, timeout và ghi nhật ký.
 */
public interface AiClient {

    AiReply complete(String prompt, AiOptions options);

    /**
     * AI-04: trả lời dần, mỗi đoạn chữ đưa vào onDelta ngay khi có; kết quả trả về là cả câu. Luồng bị interrupt
     * (người dùng bấm dừng, quá giờ) thì phải dừng đọc và đóng kết nối.
     */
    AiReply stream(ChatPrompt prompt, AiOptions options, Consumer<String> onDelta);
}
