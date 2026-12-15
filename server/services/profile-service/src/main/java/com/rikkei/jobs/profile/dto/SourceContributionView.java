package com.rikkei.jobs.profile.dto;

import com.rikkei.jobs.profile.entity.EvidenceSource;

import java.math.BigDecimal;

/**
 * Đóng góp của một nguồn bằng chứng vào điểm xác thực của kỹ năng.
 *
 * @param source nguồn bằng chứng
 * @param score  điểm nguồn (0..100)
 * @param weight trọng số cấu hình của nguồn
 * @param share  phần đóng góp {@code score × weight / Σweight} (trên các nguồn có dữ liệu), 6 chữ số thập phân
 */
public record SourceContributionView(EvidenceSource source, BigDecimal score, BigDecimal weight, BigDecimal share) {
}
