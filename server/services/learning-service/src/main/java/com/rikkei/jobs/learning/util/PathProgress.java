package com.rikkei.jobs.learning.util;

/** Tính phần trăm tiến độ lộ trình (hàm thuần, không phụ thuộc Spring). */
public final class PathProgress {

    private PathProgress() {
    }

    /** Phần trăm số bước đã xong, làm tròn nửa lên; {@code total <= 0} trả 0. */
    public static int percent(int done, int total) {
        if (total <= 0) {
            return 0;
        }
        return (2 * done * 100 + total) / (2 * total);
    }
}
