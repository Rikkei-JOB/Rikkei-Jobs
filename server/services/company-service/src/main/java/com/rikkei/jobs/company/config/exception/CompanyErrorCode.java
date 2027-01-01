package com.rikkei.jobs.company.config.exception;

import org.springframework.http.HttpStatus;

/** Mã lỗi riêng của company-service (ngoài các mã chung của common-core). */
public enum CompanyErrorCode {
    COMPANY_LOCKED(HttpStatus.FORBIDDEN, "Công ty đang bị khoá"),
    FILE_TOO_LARGE(HttpStatus.BAD_REQUEST, "Ảnh vượt quá 2MB"),
    INVALID_FILE_TYPE(HttpStatus.BAD_REQUEST, "Chỉ chấp nhận ảnh JPG hoặc PNG"),
    EXTERNAL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Không kết nối được dịch vụ tài khoản, vui lòng thử lại"),
    JOB_NOT_EDITABLE(HttpStatus.CONFLICT, "JD đang chờ duyệt hoặc đã đóng, không sửa được"),
    INVALID_JOB_STATUS(HttpStatus.CONFLICT, "Trạng thái JD không cho phép thao tác này"),
    // DN-07: cán bộ duyệt JD.
    JOB_EXPIRED(HttpStatus.CONFLICT, "JD đã quá hạn nộp, hãy trả lại để HR sửa hạn nộp"),
    // DN-03: danh sách quan tâm và lời mời ứng tuyển.
    SHORTLIST_DUPLICATE(HttpStatus.CONFLICT, "Ứng viên đã có trong danh sách quan tâm"),
    // Hai lý do nói về HR được nói thẳng…
    INVITE_LOW_MATCH(HttpStatus.CONFLICT, "Điểm khớp chưa đủ để gửi lời mời"),
    INVITE_QUOTA_FULL(HttpStatus.CONFLICT, "JD này đã dùng hết hạn mức lời mời"),
    INVITE_JOB_NOT_OPEN(HttpStatus.CONFLICT, "JD chưa được duyệt hoặc đã hết hạn nhận hồ sơ"),
    INVITE_DUPLICATE(HttpStatus.CONFLICT, "Đã có lời mời cho ứng viên này ở JD này"),
    INVITE_ALREADY_APPLIED(HttpStatus.CONFLICT, "Ứng viên đã nộp đơn cho JD này"),
    // …còn lý do thuộc về ứng viên luôn là đúng một câu trung tính này, cho cả năm trường hợp khác nhau,
    // để HR không suy ra được ứng viên đã chặn mình, đang tạm nghỉ hay đã đầy hộp lời mời.
    INVITE_NOT_ACCEPTING(HttpStatus.CONFLICT, "Ứng viên hiện không nhận lời mời"),
    // DN-01/DN-02: ảnh giới thiệu (Cloudinary).
    IMAGE_UPLOAD_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình dịch vụ lưu ảnh, vui lòng thử lại sau");

    private final HttpStatus status;
    private final String defaultMessage;

    CompanyErrorCode(HttpStatus status, String defaultMessage) {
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
