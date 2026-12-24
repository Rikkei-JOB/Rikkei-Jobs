package com.rikkei.jobs.profile.service.admin;

import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreWeightsView;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.UpdateScoreWeightsRequest;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * DG-03: lưu trọng số nguồn điểm rồi tính lại điểm mọi ứng viên.
 * Cố ý KHÔNG có @Transactional: {@link ScoreWeightService#update} tự commit khi trả về, sau đó mỗi ứng viên được tính lại
 * trong giao dịch riêng của {@link SkillProfileService#recomputeScores}, nên đọc được trọng số mới và một người lỗi
 * không làm hỏng người khác.
 */
@Service
public class ScoreWeightApplyService {
    private static final Logger log = LoggerFactory.getLogger(ScoreWeightApplyService.class);

    private final ScoreWeightService weights;
    private final SkillProfileService profiles;
    private final SkillEvidenceRepository skillEvidences;
    private final SkillScoreRepository skillScores;

    public ScoreWeightApplyService(ScoreWeightService weights, SkillProfileService profiles,
                                   SkillEvidenceRepository skillEvidences, SkillScoreRepository skillScores) {
        this.weights = weights;
        this.profiles = profiles;
        this.skillEvidences = skillEvidences;
        this.skillScores = skillScores;
    }

    public ScoreWeightsView updateAndRecompute(UpdateScoreWeightsRequest request, UUID adminId) {
        // Trọng số sai thì ném lỗi tại đây, không tính lại gì cả.
        ScoreWeightsView view = weights.update(request, adminId);

        Set<UUID> userIds = new LinkedHashSet<>(skillEvidences.findDistinctUserIds());
        userIds.addAll(skillScores.findDistinctUserIds());
        List<UUID> failed = new ArrayList<>();
        for (UUID userId : userIds) {
            try {
                profiles.recomputeScores(userId);
            } catch (Exception ex) {
                failed.add(userId);
                log.warn("Không tính lại được điểm kỹ năng của người dùng {} sau khi đổi trọng số", userId, ex);
            }
        }
        if (!failed.isEmpty()) {
            // Gộp một dòng ERROR để cảnh báo/alert thấy được tổng số ca lỗi, dù mỗi ca đã có log.warn riêng ở trên.
            log.error("Đổi trọng số: tính lại điểm thất bại cho {}/{} ứng viên; userId lỗi: {}",
                    failed.size(), userIds.size(), failed);
        }
        return view;
    }
}
