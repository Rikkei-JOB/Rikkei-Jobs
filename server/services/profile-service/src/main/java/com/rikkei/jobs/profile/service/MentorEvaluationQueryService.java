package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.CandidateSummary;
import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.InternshipSummary;
import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.MentorInternship;
import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.SkillSummary;
import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.SkillScore;
import com.rikkei.jobs.profile.repository.InternshipRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dữ liệu hồ sơ phục vụ màn đánh giá của mentor (DG-04). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MentorEvaluationQueryService {
    private static final int TASK_LIMIT = 100;

    private final InternshipRepository internships;
    private final InternshipStatisticsService statistics;
    private final SkillScoreRepository scores;
    private final SkillRepository skills;

    public List<MentorInternship> internships(String mentorEmail) {
        return internships.findAllByMentorEmail(mentorEmail.strip()).stream().map(i -> new MentorInternship(
                i.getUserId(), i.getBatchId(), i.getBatchName(), i.getTopicName(), i.getEndDate())).toList();
    }

    public CandidateSummary summary(UUID userId, String batchId) {
        var verified = scores.findAllByIdUserId(userId).stream().filter(s -> s.getVerifiedScore() != null)
                .sorted(Comparator.comparing(SkillScore::getVerifiedScore).reversed()).toList();
        var catalog = skills.findAllById(verified.stream().map(s -> s.getId().getSkillId()).toList()).stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity()));
        var skillSummaries = verified.stream().filter(s -> catalog.containsKey(s.getId().getSkillId())).map(s -> {
            Skill skill = catalog.get(s.getId().getSkillId());
            return new SkillSummary(skill.getCode(), skill.getName(), s.getVerifiedScore(), s.getLevel());
        }).toList();

        Optional<Internship> internship = batchId != null
                ? internships.findByUserIdAndBatchId(userId, batchId)
                : internships.findAllByUserId(userId).stream().max(Comparator.comparing(
                        Internship::getStartDate, Comparator.nullsFirst(Comparator.naturalOrder())));
        return new CandidateSummary(skillSummaries, internship.map(i -> {
            var tasks = statistics.acceptedTasks(i.getId(), 1, TASK_LIMIT);
            return new InternshipSummary(i.getBatchId(), i.getBatchName(), i.getTopicName(), tasks.total(), tasks.items());
        }).orElse(null));
    }
}
