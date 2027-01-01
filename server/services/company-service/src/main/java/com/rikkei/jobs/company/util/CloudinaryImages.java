package com.rikkei.jobs.company.util;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Quy tắc kiểm tra danh sách URL ảnh giới thiệu tải lên Cloudinary (DN-01/DN-02). */
public final class CloudinaryImages {

    public static final int MAX_IMAGES = 8;
    public static final int MAX_URL_LENGTH = 500;

    private CloudinaryImages() {
    }

    /**
     * Trả thông báo lỗi đầu tiên nếu danh sách URL ảnh không hợp lệ, hoặc rỗng khi hợp lệ.
     * Danh sách {@code null} hoặc rỗng luôn hợp lệ (kể cả khi chưa cấu hình {@code cloudName}).
     */
    public static Optional<String> firstError(List<String> images, String cloudName) {
        if (images == null || images.isEmpty()) {
            return Optional.empty();
        }
        if (images.size() > MAX_IMAGES) {
            return Optional.of("Tối đa 8 ảnh");
        }
        if (cloudName == null || cloudName.isBlank()) {
            return Optional.of("Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh");
        }

        Pattern pattern = Pattern.compile(
                "^https://res\\.cloudinary\\.com/"
                        + Pattern.quote(cloudName.trim())
                        + "/image/upload/[A-Za-z0-9_\\-./,]+\\.(jpg|jpeg|png)$");

        for (String url : images) {
            if (url == null || url.isBlank()) {
                return Optional.of("Đường dẫn ảnh không được để trống");
            }
            if (url.length() > MAX_URL_LENGTH) {
                return Optional.of("Đường dẫn ảnh tối đa 500 ký tự");
            }
            if (url.contains("..") || !pattern.matcher(url).matches()) {
                return Optional.of("Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống");
            }
        }

        Set<String> seen = new HashSet<>();
        for (String url : images) {
            if (!seen.add(url)) {
                return Optional.of("Ảnh bị trùng");
            }
        }
        return Optional.empty();
    }
}
