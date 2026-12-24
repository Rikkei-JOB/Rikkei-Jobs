package com.rikkei.jobs.ai.service;

/**
 * Kết quả một lần gọi qua {@link AiService}. text chỉ có khi OK; message là lý do khi không OK.
 * maskedPrompt là bản đã che dữ liệu cá nhân, đúng bản đã gửi cho mô hình và ghi nhật ký.
 */
public record AiResult(Outcome outcome, String text, String maskedPrompt, String message) {

    public enum Outcome {
        OK,
        /** Mô hình lỗi hoặc quá thời gian. */
        ERROR,
        /** Quản trị đã tắt AI. */
        DISABLED,
        /** Tài khoản đã dùng hết lượt trong ngày. */
        RATE_LIMITED
    }

    public boolean ok() {
        return outcome == Outcome.OK;
    }
}
