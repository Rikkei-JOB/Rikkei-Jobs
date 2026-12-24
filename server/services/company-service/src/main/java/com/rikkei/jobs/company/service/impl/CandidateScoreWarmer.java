package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.SkillCatalogClient;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.repository.CandidateIndexRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * NT-16: tính sẵn điểm khớp ở nền cho JD đang tuyển, để HR không phải chờ lần tính đầu (1.000 ứng viên).
 *
 * <p>Mỗi {@code app.search.warm-interval-ms} tìm JD APPROVED còn dòng chưa có hoặc stale (JD mới duyệt, JD đổi kỹ năng,
 * ứng viên mới công khai hoặc đổi điểm) rồi tính bằng đúng đường của màn tìm ({@link CandidateIndexService#refreshScores}).
 * HR tìm lúc tác vụ chưa kịp chạy thì lần tìm tự tính như trước, nên kết quả luôn đúng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CandidateScoreWarmer {

    private final CandidateIndexRepository index;
    private final CandidateIndexService candidateIndex;
    private final JobSkillRepository jobSkills;
    private final com.rikkei.jobs.company.repository.JobRepository jobs;
    private final SkillCatalogClient skillCatalog;
    private final AppProperties properties;

    @Scheduled(fixedDelayString = "${app.search.warm-interval-ms:10000}",
        initialDelayString = "${app.search.warm-interval-ms:10000}")
    public void scheduled() {
        if (properties.getSearch().isWarmEnabled()) {
            warmPendingJobs();
        }
    }

    /** Tính sẵn cho mọi JD cần; trả số JD đã tính. Lỗi ở một JD không chặn các JD khác. */
    public int warmPendingJobs() {
        List<UUID> pendingJobs = index.jobsNeedingScores();
        if (pendingJobs.isEmpty()) {
            return 0;
        }
        Map<UUID, String> names = null;
        int warmed = 0;
        for (UUID jobId : pendingJobs) {
            try {
                Long version = jobs.findById(jobId).map(com.rikkei.jobs.company.entity.Job::getVersion).orElse(null);
                if (version == null) {
                    continue;
                }
                List<JobSkill> skills = jobSkills.findByJobId(jobId);
                if (names == null) {
                    names = skillNames();
                }
                Map<UUID, String> catalog = names;
                if (candidateIndex.refreshScores(jobId, version, skills, () -> catalog) > 0) {
                    warmed++;
                }
            } catch (RuntimeException e) {
                log.warn("Không tính sẵn được điểm khớp cho JD {}: {}", jobId, e.getMessage());
            }
        }
        if (warmed > 0) {
            log.debug("Tính sẵn điểm khớp cho {} JD", warmed);
        }
        return warmed;
    }

    /** GET /skills của profile-service là công khai nên gọi được mà không cần token của HR. */
    private Map<UUID, String> skillNames() {
        Map<UUID, String> names = new HashMap<>();
        for (CatalogSkill skill : skillCatalog.skills(null)) {
            if (skill.name() != null && !skill.name().isBlank()) {
                names.put(skill.id(), skill.name());
            }
        }
        return names;
    }
}
