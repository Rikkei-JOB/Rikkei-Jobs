package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.MissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.TopMissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingEnrollmentResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingSummaryResponse;
import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.mapper.UpskillingMapper;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.EnrollmentRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.GapRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.MissingSkillCount;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.TargetRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.UserPage;
import com.rikkei.jobs.learning.service.UpskillingService;
import com.rikkei.jobs.learning.util.GapCalculator;
import com.rikkei.jobs.learning.util.UpskillingFilter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Ghép dữ liệu màn đào tạo bổ sung. Không dùng {@code @Transactional}: service có gọi HTTP
 * (danh mục kỹ năng) nên không giữ kết nối DB trong lúc chờ.
 */
@Service
@RequiredArgsConstructor
public class UpskillingServiceImpl implements UpskillingService {

    private static final int TOP_LIMIT = 5;
    private static final int EXPORT_BATCH_SIZE = 500;

    private final UpskillingQueryRepository repository;
    private final CandidateCohortRepository cohortRepository;
    private final SkillCatalogClient skillCatalogClient;
    private final UpskillingMapper mapper;

    @Override
    public PageResponse<UpskillingRowResponse> list(
            String courseName, String classCode, String status, String skillId, int page, int size) {
        if (page < 1) {
            throw new BadRequestException("Trang phải từ 1 trở lên");
        }
        if (size < 1 || size > 100) {
            throw new BadRequestException("Kích thước trang phải từ 1 đến 100");
        }
        UpskillingFilter filter = new UpskillingFilter(
                blankToNull(courseName), blankToNull(classCode), parseStatus(status), parseSkillId(skillId));

        UserPage userPage = repository.findUserPage(filter, page, size);
        List<UUID> userIds = userPage.userIds();
        PageRequest pageRequest = PageRequest.of(page - 1, size);
        if (userIds.isEmpty()) {
            return PageResponse.of(new PageImpl<UpskillingRowResponse>(List.of(), pageRequest, userPage.total()), List.of());
        }

        // Lỗi danh mục để LearningException(EXTERNAL_UNAVAILABLE) nổi lên (503), không trả tên rỗng.
        // Gọi sau các truy vấn DB của lô như trước đây.
        List<UpskillingRowResponse> rows = buildRows(userIds, null);
        return PageResponse.of(new PageImpl<>(userIds, pageRequest, userPage.total()), rows);
    }

    @Override
    public List<UpskillingRowResponse> listAll(String courseName, String classCode, String status, String skillId) {
        UpskillingFilter filter = new UpskillingFilter(
                blankToNull(courseName), blankToNull(classCode), parseStatus(status), parseSkillId(skillId));

        long total = repository.countUsers(filter);
        if (total > MAX_EXPORT_ROWS) {
            throw new BadRequestException("Có " + total
                    + " ứng viên khớp bộ lọc, vượt giới hạn 5000; hãy lọc bớt trước khi xuất");
        }
        if (total == 0) {
            return List.of();
        }
        List<UUID> userIds = repository.findUserIds(filter, MAX_EXPORT_ROWS);
        if (userIds.isEmpty()) {
            return List.of();
        }
        // Danh mục chỉ gọi một lần cho cả lần xuất, dùng chung cho mọi lô.
        Map<UUID, CatalogSkill> catalog = skillCatalogClient.catalog();
        List<UpskillingRowResponse> rows = new java.util.ArrayList<>(userIds.size());
        for (int from = 0; from < userIds.size(); from += EXPORT_BATCH_SIZE) {
            List<UUID> batch = userIds.subList(from, Math.min(from + EXPORT_BATCH_SIZE, userIds.size()));
            rows.addAll(buildRows(batch, catalog));
        }
        return rows;
    }

    /**
     * Dựng dòng cho một nhóm userId, giữ đúng thứ tự đầu vào; cohort không còn thì bỏ dòng.
     * {@code catalog == null} nghĩa là tự lấy danh mục (sau các truy vấn DB của nhóm).
     */
    private List<UpskillingRowResponse> buildRows(List<UUID> userIds, Map<UUID, CatalogSkill> catalogOrNull) {
        Map<UUID, CandidateCohort> cohorts = new HashMap<>();
        for (CandidateCohort c : cohortRepository.findAllById(userIds)) {
            cohorts.put(c.getUserId(), c);
        }
        Map<UUID, List<EnrollmentRow>> enrollments = repository.enrollmentsByUser(userIds);
        Map<UUID, TargetRow> targets = repository.targetsByUser(userIds);
        Map<UUID, List<GapRow>> gaps = repository.gapsByUser(userIds);

        Set<String> courseIds = new LinkedHashSet<>();
        enrollments.values().forEach(list -> list.forEach(e -> courseIds.add(e.lmsCourseId())));
        Map<String, String> courseNames = repository.courseNamesByLmsCourseId(courseIds);
        Map<UUID, CatalogSkill> catalog = catalogOrNull != null ? catalogOrNull : skillCatalogClient.catalog();

        List<UpskillingRowResponse> rows = new java.util.ArrayList<>(userIds.size());
        for (UUID userId : userIds) {
            CandidateCohort cohort = cohorts.get(userId);
            if (cohort == null) {
                continue;
            }
            rows.add(buildRow(cohort, enrollments.get(userId), targets.get(userId), gaps.get(userId),
                    courseNames, catalog));
        }
        return rows;
    }

    @Override
    public UpskillingSummaryResponse summary() {
        long learning = repository.countLearning();
        long completed = repository.countCompleted();
        List<MissingSkillCount> counts = repository.missingSkillCounts();
        if (counts.isEmpty()) {
            return mapper.toSummary(learning, completed, List.of());
        }
        Map<UUID, CatalogSkill> catalog = skillCatalogClient.catalog();
        List<TopMissingSkillResponse> top = counts.stream()
                .map(c -> new TopMissingSkillResponse(c.skillId(), skillName(catalog, c.skillId()), c.candidateCount()))
                .sorted(Comparator.comparingLong(TopMissingSkillResponse::candidateCount).reversed()
                        .thenComparing(TopMissingSkillResponse::name, String.CASE_INSENSITIVE_ORDER))
                .limit(TOP_LIMIT)
                .toList();
        return mapper.toSummary(learning, completed, top);
    }

    private UpskillingRowResponse buildRow(
            CandidateCohort cohort,
            List<EnrollmentRow> enrollmentRows,
            TargetRow targetRow,
            List<GapRow> gapRows,
            Map<String, String> courseNames,
            Map<UUID, CatalogSkill> catalog) {
        TargetResponse target =
                targetRow == null ? null : new TargetResponse(targetRow.type(), targetRow.id(), targetRow.name());

        List<UpskillingEnrollmentResponse> enrollments = enrollmentRows == null
                ? List.of()
                : enrollmentRows.stream()
                        .map(e -> mapper.toEnrollment(e, courseNames.get(e.lmsCourseId())))
                        .toList();

        List<MissingSkillResponse> missing = List.of();
        Integer readiness = null;
        if (gapRows != null && !gapRows.isEmpty()) {
            int achieved = (int) gapRows.stream().filter(g -> g.gap().signum() == 0).count();
            readiness = GapCalculator.readiness(achieved, gapRows.size());
            missing = gapRows.stream()
                    .filter(g -> g.gap().signum() > 0)
                    .map(g -> mapper.toMissingSkill(g.skillId(), nameOrNull(catalog, g.skillId()), g.gap()))
                    .sorted(Comparator.comparing(MissingSkillResponse::gap).reversed()
                            .thenComparing(MissingSkillResponse::name))
                    .toList();
        }
        return mapper.toRow(cohort, target, missing, enrollments, readiness);
    }

    private static String nameOrNull(Map<UUID, CatalogSkill> catalog, UUID skillId) {
        CatalogSkill skill = catalog.get(skillId);
        return skill == null ? null : skill.name();
    }

    private static String skillName(Map<UUID, CatalogSkill> catalog, UUID skillId) {
        String name = nameOrNull(catalog, skillId);
        return name == null || name.isBlank() ? skillId.toString() : name;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static EnrollmentStatus parseStatus(String status) {
        String value = blankToNull(status);
        if (value == null) {
            return null;
        }
        try {
            return EnrollmentStatus.valueOf(value.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Trạng thái không hợp lệ, chỉ nhận ENROLLED, IN_PROGRESS hoặc COMPLETED");
        }
    }

    private static UUID parseSkillId(String skillId) {
        String value = blankToNull(skillId);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Mã kỹ năng không đúng định dạng UUID");
        }
    }
}
