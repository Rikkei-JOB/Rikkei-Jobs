package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.client.LearningTargetClient;
import com.rikkei.jobs.profile.client.LearningTargetClient.LearningTarget;
import com.rikkei.jobs.profile.dto.CompositeIndexView;
import com.rikkei.jobs.profile.entity.SkillLevel;
import com.rikkei.jobs.profile.entity.SkillScore;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Dịch vụ tính chỉ số năng lực chung của ứng viên theo vị trí mục tiêu (DG-03).
 *
 * <p>Không đặt {@code @Transactional} ở cấp lớp hay phương thức vì có lời gọi HTTP sang
 * learning-service; việc đọc bảng {@code skill_scores} dùng giao dịch riêng của repository.
 */
@Service
public class CompositeIndexService {

    public static final String REASON_NO_TARGET = "NO_TARGET";
    public static final String REASON_JOB_TARGET = "JOB_TARGET";
    public static final String REASON_NO_SKILLS = "NO_SKILLS";

    private static final String TARGET_TYPE_JOB = "JOB";
    private static final String TARGET_TYPE_POSITION = "POSITION";
    private static final int SCORE_SCALE = 6;

    private final LearningTargetClient client;
    private final SkillScoreRepository scores;
    private final SkillScoreCalculator calculator;

    public CompositeIndexService(
            LearningTargetClient client,
            SkillScoreRepository scores,
            SkillScoreCalculator calculator) {
        this.client = Objects.requireNonNull(client, "Client mục tiêu học tập là bắt buộc");
        this.scores = Objects.requireNonNull(scores, "Kho điểm kỹ năng là bắt buộc");
        this.calculator = Objects.requireNonNull(calculator, "Bộ tính điểm kỹ năng là bắt buộc");
    }

    /**
     * Tính chỉ số năng lực chung hiện hành của ứng viên từ mục tiêu học tập và điểm kỹ năng đã xác thực.
     *
     * @param userId định danh ứng viên
     * @return kết quả chỉ số năng lực chung
     */
    public CompositeIndexView compute(UUID userId) {
        Objects.requireNonNull(userId, "Định danh người dùng là bắt buộc");

        Optional<LearningTarget> found = client.find(userId);
        if (found.isEmpty()) {
            return new CompositeIndexView(null, null, null, null, true);
        }

        LearningTarget target = found.get();
        String targetType = target.targetType();
        if (targetType == null) {
            return new CompositeIndexView(null, null, null, REASON_NO_TARGET, false);
        }
        if (TARGET_TYPE_JOB.equals(targetType)) {
            return new CompositeIndexView(null, null, null, REASON_JOB_TARGET, false);
        }
        if (!TARGET_TYPE_POSITION.equals(targetType)) {
            return new CompositeIndexView(null, null, null, null, true);
        }

        List<UUID> uniqueSkillIds = target.skillIds() == null
                ? List.of()
                : target.skillIds().stream().filter(Objects::nonNull).distinct().toList();
        if (uniqueSkillIds.isEmpty()) {
            return new CompositeIndexView(null, null, target.targetName(), REASON_NO_SKILLS, false);
        }

        Map<UUID, BigDecimal> verifiedBySkill = new HashMap<>();
        for (SkillScore row : scores.findAllByIdUserId(userId)) {
            if (row.getId() != null && row.getId().getSkillId() != null && row.getVerifiedScore() != null) {
                verifiedBySkill.put(row.getId().getSkillId(), row.getVerifiedScore());
            }
        }

        BigDecimal total = BigDecimal.ZERO;
        for (UUID skillId : uniqueSkillIds) {
            total = total.add(verifiedBySkill.getOrDefault(skillId, BigDecimal.ZERO));
        }

        BigDecimal count = BigDecimal.valueOf(uniqueSkillIds.size());
        BigDecimal score = total.divide(count, SCORE_SCALE, RoundingMode.HALF_UP);
        SkillLevel level = calculator.levelOf(total, count);
        return new CompositeIndexView(score, level, target.targetName(), null, false);
    }
}
