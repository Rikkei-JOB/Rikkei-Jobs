package com.rikkei.jobs.company.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DN-03: một dòng của bảng JD, kèm số đơn theo trạng thái.
 *
 * <p>KHÔNG thay {@code GET /companies/me/jobs/summary} của DN-02/DN-05: endpoint đó đếm JD theo trạng thái JD
 * và đang được trang /hr/jobs dùng. Đây là một nghĩa khác hẳn nên là một endpoint khác.
 */
public record JobApplicationStatsResponse(List<Item> items) {

    public record Item(UUID jobId, String title, String status, LocalDate deadline,
                       Map<String, Long> counts, long invitedCount, long appliedFromInviteCount, long totalApplications) {}
}
