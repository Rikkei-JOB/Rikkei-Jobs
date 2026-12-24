package com.rikkei.jobs.recruitment.exception;

/**
 * DN-03: mã lỗi khi không gửi được lời mời.
 *
 * <p>Năm lý do thuộc về ứng viên (chặn công ty, tạm nghỉ, lệch cấp độ, đầy hộp lời mời, đang trong 30 ngày nguội)
 * đều quy về đúng một mã {@code INVITE_NOT_ACCEPTING} với cùng một câu. HR không bao giờ phân biệt được chúng.
 */
public enum InviteErrorCode {
    INVITE_DUPLICATE("Đã có lời mời cho ứng viên này ở JD này."),
    INVITE_MESSAGE_LENGTH("Lời nhắn phải từ 50 đến 500 ký tự."),
    INVITE_LOW_MATCH("Điểm khớp chưa đủ để gửi lời mời."),
    INVITE_QUOTA_FULL("JD này đã dùng hết hạn mức lời mời."),
    INVITE_NOT_ACCEPTING("Ứng viên hiện không nhận lời mời."),
    INVITE_ALREADY_ANSWERED("Lời mời này đã được trả lời.");

    private final String message;

    InviteErrorCode(String message) { this.message = message; }

    public String message() { return message; }
}
