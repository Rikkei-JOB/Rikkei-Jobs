package com.rikkei.jobs.profile.service.badge;

/**
 * Quy tắc đánh giá điều kiện đạt một huy hiệu đã xác thực (DG-03).
 */
public interface BadgeRule {

    /**
     * Kiểm tra dữ liệu hiện tại của ứng viên có thoả điều kiện huy hiệu hay không.
     */
    boolean isMet(BadgeFacts facts);

    /**
     * Mô tả điều kiện đạt huy hiệu bằng tiếng Việt để hiển thị cho người dùng.
     */
    String describe();
}
