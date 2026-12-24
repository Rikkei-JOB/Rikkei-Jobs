package com.rikkei.jobs.ai.entity;

/** OK: mô hình trả lời. ERROR: lỗi hoặc quá hạn. BLOCKED: không gọi mô hình (AI tắt hoặc vượt hạn mức). */
public enum AiCallStatus {
    OK,
    ERROR,
    BLOCKED
}
