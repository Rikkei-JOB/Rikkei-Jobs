package com.rikkei.jobs.company.util;

import java.util.Collection;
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

    /** Như bản 3 tham số, coi mọi URL đều là mới thêm. */
    public static Optional<String> firstError(List<String> images, String cloudName) {
        return firstError(images, cloudName, List.of());
    }

    /**
     * Trả thông báo lỗi đầu tiên nếu danh sách URL ảnh không hợp lệ, hoặc rỗng khi hợp lệ.
     * Danh sách {@code null} hoặc rỗng luôn hợp lệ (kể cả khi chưa cấu hình {@code cloudName}).
     * URL đã có trong {@code existing} (đang lưu ở bản ghi) không bị kiểm lại host/định dạng, để việc mất hoặc đổi
     * cấu hình Cloudinary không chặn HR lưu; các kiểm tra số lượng, rỗng, trùng và độ dài vẫn áp dụng.
     */
    public static Optional<String> firstError(List<String> images, String cloudName, Collection<String> existing) {
        if (images == null || images.isEmpty()) {
            return Optional.empty();
        }
        if (images.size() > MAX_IMAGES) {
            return Optional.of("Tối đa 8 ảnh");
        }
        Set<String> stored = existing == null ? Set.of() : new HashSet<>(existing);
        boolean cloudNameMissing = cloudName == null || cloudName.isBlank();
        boolean hasNewImage = images.stream().anyMatch(url -> url == null || !stored.contains(url));
        if (cloudNameMissing && hasNewImage) {
            return Optional.of("Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh");
        }

        Pattern pattern = cloudNameMissing ? null : Pattern.compile(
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
            // pattern chỉ null khi mọi URL đều đã lưu, nên nhánh này không bao giờ dùng tới pattern null.
            if (!stored.contains(url) && (url.contains("..") || !pattern.matcher(url).matches())) {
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
