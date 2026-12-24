package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.OwnSkill;
import com.rikkei.jobs.assessment.dto.response.SkillComparisonItem;
import com.rikkei.jobs.assessment.dto.response.SkillComparisonItem.SkillRef;
import com.rikkei.jobs.assessment.service.SkillComparisonService;
import com.rikkei.jobs.assessment.util.SkillComparisonCalculator;
import com.rikkei.jobs.assessment.util.SkillComparisonCalculator.Result;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Đọc điểm kỹ năng từ profile-service, giữ các kỹ năng đã tự chấm và tính độ lệch so với điểm đo. */
@Service
@RequiredArgsConstructor
public class SkillComparisonServiceImpl implements SkillComparisonService {

    private final ProfileSkillClient profileSkillClient;

    @Override
    public List<SkillComparisonItem> compare(String bearerToken) {
        return profileSkillClient.readOwnSkills(bearerToken).stream()
                .filter(skill -> skill.selfScore() != null)
                .map(this::toComparisonItem)
                .toList();
    }

    private SkillComparisonItem toComparisonItem(OwnSkill skill) {
        Result result = SkillComparisonCalculator.compare(skill.verifiedScore(), skill.selfScore());
        return new SkillComparisonItem(
                new SkillRef(skill.id(), skill.code(), skill.name()),
                skill.verifiedScore(),
                skill.selfScore(),
                result.gap(),
                result.flag());
    }
}
