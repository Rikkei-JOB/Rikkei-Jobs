package com.rikkei.jobs.common.pagination;

import com.rikkei.jobs.common.config.exception.BadRequestException;

/** Kiểm tra offset trước khi chuyển sang chỉ số trang của JPA. */
public final class PageBounds {
    private PageBounds() {}

    public static int index(int page, int size) {
        if (page < 1 || size < 1 || (long) (page - 1) * size > Integer.MAX_VALUE) {
            throw new BadRequestException("Phân trang không hợp lệ.");
        }
        return page - 1;
    }
}
