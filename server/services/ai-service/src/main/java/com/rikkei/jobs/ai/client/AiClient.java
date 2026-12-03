package com.rikkei.jobs.ai.client;

/**
 * Một lần gọi mô hình: prompt vào, văn bản ra. Lỗi thì ném exception. Chỉ AiService được gọi interface này;
 * AiService lo che dữ liệu, hạn mức, timeout và ghi nhật ký.
 */
public interface AiClient {

    AiReply complete(String prompt, AiOptions options);
}
