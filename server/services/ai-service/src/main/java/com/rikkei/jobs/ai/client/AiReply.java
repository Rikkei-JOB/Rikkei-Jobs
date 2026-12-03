package com.rikkei.jobs.ai.client;

/** Văn bản mô hình trả về và số token (null nếu provider không báo). */
public record AiReply(String text, Integer tokensIn, Integer tokensOut) {
}
