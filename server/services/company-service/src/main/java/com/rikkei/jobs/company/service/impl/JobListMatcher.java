package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.company.client.ProfileSkillClient;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.util.MatchCalculator;
import com.rikkei.jobs.company.util.MatchCalculator.JobSkillInput;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tính điểm khớp 0–100 hàng loạt cho nhiều JD của một ứng viên (DN-04).
 *
 * <p>Gọi profile-service đúng một lần lấy điểm kỹ năng đã xác minh, tải kỹ năng các JD bằng một truy vấn rồi chạy
 * {@link MatchCalculator} trong bộ nhớ. Cố ý không dùng {@code @Transactional} để lời gọi HTTP không nằm trong
 * transaction DB, và không ghi bảng đệm {@code match_scores}.
 */
@Component
@RequiredArgsConstructor
public class JobListMatcher {

    private final ProfileSkillClient profileSkills;
    private final JobSkillRepository jobSkills;

    /**
     * Tính điểm khớp 0–100 cho từng JD trong {@code jobIds} với ứng viên {@code candidateId}.
     *
     * <p>Nếu {@code jobIds} rỗng thì trả map rỗng và không gọi profile-service. Kết quả luôn có khoá cho mọi phần tử
     * trong {@code jobIds} (JD không có kỹ năng nhận điểm 0). Lỗi {@code CompanyException} từ profile-service được ném
     * thẳng ra ngoài để nơi gọi quyết định xử lý.
     */
    public Map<UUID, Integer> scores(Collection<UUID> jobIds, UUID candidateId, String authorization) {
        if (jobIds == null || jobIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BigDecimal> verified = profileSkills.verifiedScores(candidateId, authorization);
        Map<UUID, BigDecimal> safeVerified = verified == null ? Map.of() : verified;
        Map<UUID, List<JobSkillInput>> byJob = jobSkills.findByJobIdIn(jobIds).stream()
                .collect(Collectors.groupingBy(
                        JobSkill::getJobId,
                        Collectors.mapping(
                                s -> new JobSkillInput(
                                        s.getSkillId(), s.getSkillId().toString(), s.isRequired(), s.getMinScore()),
                                Collectors.toList())));
        Map<UUID, Integer> result = new LinkedHashMap<>();
        for (UUID jobId : jobIds) {
            result.computeIfAbsent(jobId,
                    id -> MatchCalculator.calculate(byJob.getOrDefault(id, List.of()), safeVerified).score());
        }
        return Collections.unmodifiableMap(result);
    }
}
