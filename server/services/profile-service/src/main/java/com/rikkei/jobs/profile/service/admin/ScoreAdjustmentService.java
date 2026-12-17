package com.rikkei.jobs.profile.service.admin;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreAdjustmentView;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.SetScoreAdjustmentRequest;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.SkillScoreId;
import com.rikkei.jobs.profile.entity.admin.ChangeEntity;
import com.rikkei.jobs.profile.entity.admin.ScoreAdjustment;
import com.rikkei.jobs.profile.exception.FieldValidationException;
import com.rikkei.jobs.profile.mapper.ScoreAdjustmentMapper;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import com.rikkei.jobs.profile.repository.admin.ScoreAdjustmentRepository;
import com.rikkei.jobs.profile.service.SkillProfileService;
import com.rikkei.jobs.profile.service.sync.CandidateDirectory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DG-03 M2: admin đặt, bỏ và xem lịch sử điểm chỉnh tay của một kỹ năng. Mỗi thao tác chạy dưới khoá hồ sơ,
 * ghi change_logs rồi tính lại điểm trong cùng giao dịch.
 */
@Service
public class ScoreAdjustmentService {
    private static final BigDecimal MAX_SCORE = BigDecimal.valueOf(100);

    private final ScoreAdjustmentRepository adjustments;
    private final ScoreAdjustmentMapper mapper;
    private final SkillProfileService skillProfile;
    private final SkillRepository skills;
    private final SkillScoreRepository scores;
    private final CandidateDirectory candidates;
    private final ChangeLogService changeLogs;
    private final Clock clock;

    public ScoreAdjustmentService(ScoreAdjustmentRepository adjustments, ScoreAdjustmentMapper mapper,
                                  SkillProfileService skillProfile, SkillRepository skills,
                                  SkillScoreRepository scores, CandidateDirectory candidates,
                                  ChangeLogService changeLogs, @Qualifier("skillProfileClock") Clock clock) {
        this.adjustments = adjustments;
        this.mapper = mapper;
        this.skillProfile = skillProfile;
        this.skills = skills;
        this.scores = scores;
        this.candidates = candidates;
        this.changeLogs = changeLogs;
        this.clock = clock;
    }

    @Transactional
    public ScoreAdjustmentView set(UUID userId, UUID skillId, SetScoreAdjustmentRequest request, UUID adminId) {
        String reason = request.reason() == null ? "" : request.reason().strip();
        if (reason.isEmpty()) {
            throw new FieldValidationException("reason", "Phải nhập lý do chỉnh điểm");
        }
        if (request.score() == null) {
            throw new FieldValidationException("score", "Phải nhập điểm");
        }
        BigDecimal score = request.score().setScale(6, RoundingMode.HALF_UP);
        if (score.signum() < 0 || score.compareTo(MAX_SCORE) > 0) {
            throw new FieldValidationException("score", "Điểm phải nằm trong khoảng từ 0 đến 100");
        }
        Skill skill = requireTarget(userId, skillId);
        skillProfile.lockForUpdate(userId);

        BigDecimal oldScore = currentVerifiedScore(userId, skillId);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        adjustments.findByUserIdAndSkillIdAndRemovedAtIsNull(userId, skillId).ifPresent(active -> {
            active.setRemovedAt(now);
            active.setRemovedBy(adminId);
            adjustments.saveAndFlush(active);
        });

        ScoreAdjustment row = new ScoreAdjustment();
        row.setId(UUID.randomUUID());
        row.setUserId(userId);
        row.setSkillId(skillId);
        row.setOldScore(oldScore);
        row.setNewScore(score);
        row.setReason(reason);
        row.setAdminId(adminId);
        row.setCreatedAt(now);
        row.setRemovedAt(null);
        adjustments.saveAndFlush(row);

        skillProfile.recomputeScores(userId);
        changeLogs.record(ChangeEntity.SCORE_ADJUSTMENT, userId, "score:" + skill.getCode(), oldScore, score,
                reason, adminId);
        return mapper.toView(row);
    }

    @Transactional
    public ScoreAdjustmentView remove(UUID userId, UUID skillId, UUID adminId) {
        Skill skill = requireTarget(userId, skillId);
        skillProfile.lockForUpdate(userId);
        ScoreAdjustment active = adjustments.findByUserIdAndSkillIdAndRemovedAtIsNull(userId, skillId)
                .orElseThrow(() -> new ResourceNotFoundException("Kỹ năng này chưa có điểm chỉnh tay"));
        active.setRemovedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        active.setRemovedBy(adminId);
        adjustments.saveAndFlush(active);

        skillProfile.recomputeScores(userId);
        BigDecimal restored = currentVerifiedScore(userId, skillId);
        changeLogs.record(ChangeEntity.SCORE_ADJUSTMENT, userId, "score:" + skill.getCode(), active.getNewScore(),
                restored, null, adminId);
        return mapper.toView(active);
    }

    @Transactional(readOnly = true)
    public List<ScoreAdjustmentView> history(UUID userId, UUID skillId) {
        requireTarget(userId, skillId);
        return adjustments.findAllByUserIdAndSkillIdOrderByCreatedAtDescIdAsc(userId, skillId).stream()
                .map(mapper::toView).toList();
    }

    private Skill requireTarget(UUID userId, UUID skillId) {
        if (candidates.find(userId).isEmpty()) {
            throw new ResourceNotFoundException("Không tìm thấy ứng viên");
        }
        return skills.findById(skillId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy kỹ năng"));
    }

    private BigDecimal currentVerifiedScore(UUID userId, UUID skillId) {
        return scores.findById(new SkillScoreId(userId, skillId)).map(s -> s.getVerifiedScore()).orElse(null);
    }
}
