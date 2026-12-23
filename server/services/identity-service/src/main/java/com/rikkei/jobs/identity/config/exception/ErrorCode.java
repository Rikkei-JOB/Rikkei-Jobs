package com.rikkei.jobs.identity.config.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    INVALID_OLD_PASSWORD(HttpStatus.BAD_REQUEST, "Mật khẩu cũ không đúng"),
    SAME_PASSWORD(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải khác mật khẩu cũ"),
    RESET_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn"),

    REGISTRATION_INVALID(HttpStatus.BAD_REQUEST, "Mật khẩu xác nhận không khớp hoặc vượt quá 72 byte."),
    REGISTRATION_EXISTS(HttpStatus.CONFLICT, "Email đã có tài khoản hoặc yêu cầu xét duyệt. Vui lòng đăng nhập hoặc liên hệ quản trị viên."),
    GOOGLE_PROFILE_REQUIRED(HttpStatus.CONFLICT, "Bổ sung thông tin để quản trị viên hoặc cán bộ duyệt tài khoản."),
    GOOGLE_PENDING(HttpStatus.FORBIDDEN, "Tài khoản đang chờ quản trị viên hoặc cán bộ duyệt. Sau khi được duyệt, hãy đăng nhập lại bằng Google."),
    GOOGLE_REJECTED(HttpStatus.FORBIDDEN, "Yêu cầu đã bị từ chối. Vui lòng liên hệ quản trị viên."),
    GOOGLE_REVIEW_CONFLICT(HttpStatus.CONFLICT, "Yêu cầu đã thay đổi hoặc tài khoản HR chưa được cấp cho công ty đang hoạt động. Hãy tải lại danh sách."),
    GOOGLE_LINK_REQUIRED(HttpStatus.CONFLICT, "Xác nhận mật khẩu Rikkei Jobs để liên kết tài khoản Google."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng"),
    INVALID_TICKET(HttpStatus.UNAUTHORIZED, "Vé SSO không hợp lệ"),
    TICKET_EXPIRED(HttpStatus.UNAUTHORIZED, "Vé SSO đã hết hạn"),
    TICKET_ALREADY_USED(HttpStatus.UNAUTHORIZED, "Vé SSO đã được sử dụng"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập hoặc phiên đã hết hạn"),

    MUST_CHANGE_PASSWORD(HttpStatus.FORBIDDEN, "Bạn phải đổi mật khẩu trước khi tiếp tục"),
    ACCOUNT_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "Tài khoản đang bị khoá"),
    ACCOUNT_DISABLED(HttpStatus.FORBIDDEN, "Tài khoản đã bị khoá"),

    EMAIL_EXISTS(HttpStatus.CONFLICT, "Email đã được sử dụng"),
    INVALID_SERVICE_KEY(HttpStatus.UNAUTHORIZED, "Thiếu hoặc sai khoá dịch vụ nội bộ"),

    LMS_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "Không kết nối được LMS"),
    MAIL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Không gửi được email, vui lòng thử lại");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
