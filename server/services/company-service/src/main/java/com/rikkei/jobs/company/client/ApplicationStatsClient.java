package com.rikkei.jobs.company.client;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DN-03: số đơn theo trạng thái cho từng JD, lấy từ recruitment-service.
 *
 * <p>Đơn thuộc recruitment nên company không tự đếm được. Một lời gọi trả luôn cả hai số về lời mời,
 * để bảng JD của HR không phải gọi sang recruitment hai lần.
 */
public interface ApplicationStatsClient {

    /** {@code counts} đủ 6 khoá trạng thái; đơn đã rút (WITHDRAWN) không được đếm. */
    record JobStats(Map<String, Long> counts, long invitedCount, long appliedFromInviteCount, long totalApplications) {}

    Map<UUID, JobStats> statsFor(List<UUID> jobIds, String authorization);
}
