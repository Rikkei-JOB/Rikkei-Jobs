package com.rikkei.jobs.ai.client;

/**
 * Một lần gọi mô hình: prompt vào, văn bản ra. Lỗi thì ném exception. Chỉ AiService được gọi interface này;
 * AiService lo timeout, ghi log và trả rỗng để nơi gọi dùng câu mặc định.
 */
public interface AiClient {

    String complete(String prompt);
}
