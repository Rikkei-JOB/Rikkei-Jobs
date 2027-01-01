package com.rikkei.jobs.company.dto.response;

/**
 * Thông tin chữ ký một lần để trình duyệt tải ảnh giới thiệu thẳng lên Cloudinary (DN-01/DN-02).
 * Bản ghi này không bao giờ chứa {@code apiSecret}; secret chỉ dùng ở phía server để tạo {@code signature}.
 */
public record CloudinarySignResponse(
        String cloudName,
        String apiKey,
        long timestamp,
        String signature,
        String folder,
        String allowedFormats) {
}
