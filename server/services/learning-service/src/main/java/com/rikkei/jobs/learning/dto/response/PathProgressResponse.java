package com.rikkei.jobs.learning.dto.response;

/** Tiến độ lộ trình: số bước đã xong, tổng số bước và phần trăm (làm tròn nửa lên). */
public record PathProgressResponse(int done, int total, int percent) {
}
