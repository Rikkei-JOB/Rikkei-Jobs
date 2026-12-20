package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.client.CohortInfo;
import com.rikkei.jobs.learning.client.ProfileCohortClient;
import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.service.CohortSyncService;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Triển khai đồng bộ cohort. Cố ý KHÔNG dùng {@code @Transactional}: có gọi HTTP sang profile-service,
 * không giữ kết nối DB trong lúc chờ.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CohortSyncServiceImpl implements CohortSyncService {

    private final ProfileCohortClient profileCohortClient;
    private final CandidateCohortRepository repository;

    @Override
    public void sync(UUID userId) {
        Optional<CohortInfo> found = profileCohortClient.find(userId);
        if (found.isEmpty()) {
            log.info("Ứng viên {} chưa có hồ sơ cohort, bỏ qua đồng bộ", userId);
            return;
        }
        CohortInfo info = found.get();
        String fullName = info.fullName().strip();
        String classCode = info.classCode().strip();
        String courseName = info.courseName().strip();

        if (repository.updateCohort(userId, fullName, classCode, courseName, Instant.now()) > 0) {
            return;
        }
        CandidateCohort cohort = new CandidateCohort();
        cohort.setUserId(userId);
        cohort.setFullName(fullName);
        cohort.setClassCode(classCode);
        cohort.setCourseName(courseName);
        cohort.setSyncedAt(Instant.now());
        try {
            repository.save(cohort);
        } catch (DataIntegrityViolationException e) {
            // Request khác vừa chèn cùng userId: cập nhật lại đúng một lần.
            repository.updateCohort(userId, fullName, classCode, courseName, Instant.now());
        }
    }

    @Override
    public int backfillMissing() {
        int synced = 0;
        for (UUID userId : repository.findUserIdsWithoutCohort()) {
            try {
                sync(userId);
                synced++;
            } catch (RuntimeException ex) {
                log.warn("Không đồng bộ được cohort của người dùng {}: {}", userId, ex.getClass().getSimpleName());
            }
        }
        return synced;
    }
}
