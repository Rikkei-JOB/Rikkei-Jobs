package com.rikkei.jobs.profile.service.badge;

import com.rikkei.jobs.profile.dto.BadgeView;
import com.rikkei.jobs.profile.entity.Badge;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.SkillEvidence;
import com.rikkei.jobs.profile.entity.SkillScore;
import com.rikkei.jobs.profile.entity.UserBadge;
import com.rikkei.jobs.profile.mapper.BadgeMapper;
import com.rikkei.jobs.profile.repository.BadgeRepository;
import com.rikkei.jobs.profile.repository.InternshipRepository;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import com.rikkei.jobs.profile.repository.UserBadgeRepository;
import com.rikkei.jobs.profile.service.badge.BadgeFacts.SkillFact;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Cấp, thu hồi và liệt kê huy hiệu của ứng viên theo điểm hiện tại (DG-03 M3). */
@Service
public class BadgeService {
    static final String UNSUPPORTED_CONDITION = "Điều kiện chưa được hỗ trợ";

    private final BadgeRepository badges;
    private final UserBadgeRepository userBadges;
    private final SkillScoreRepository scores;
    private final SkillEvidenceRepository evidences;
    private final SkillRepository skills;
    private final InternshipRepository internships;
    private final BadgeRuleParser parser;
    private final BadgeMapper mapper;
    private final Clock clock;

    public BadgeService(BadgeRepository badges, UserBadgeRepository userBadges, SkillScoreRepository scores,
                        SkillEvidenceRepository evidences, SkillRepository skills, InternshipRepository internships,
                        BadgeRuleParser parser, BadgeMapper mapper, @Qualifier("skillProfileClock") Clock clock) {
        this.badges = badges;
        this.userBadges = userBadges;
        this.scores = scores;
        this.evidences = evidences;
        this.skills = skills;
        this.internships = internships;
        this.parser = parser;
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * Đánh giá lại mọi huy hiệu của ứng viên theo điểm hiện tại: cấp mới, thu hồi hoặc cấp lại.
     * Người gọi phải đã giữ khoá hồ sơ của ứng viên (cùng giao dịch); nhờ đó mỗi (người dùng, huy hiệu)
     * chỉ có tối đa một dòng hiệu lực. Quy tắc lạ hoặc hỏng bị bỏ qua, không thu hồi huy hiệu đang có.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluate(UUID userId) {
        BadgeFacts facts = buildFacts(userId);
        Map<UUID, UserBadge> held = new HashMap<>();
        for (UserBadge row : userBadges.findAllByUserIdAndRevokedAtIsNull(userId)) {
            held.put(row.getBadgeId(), row);
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        for (Badge badge : badges.findAll()) {
            Optional<BadgeRule> rule = parser.parse(badge.getRule());
            if (rule.isEmpty()) {
                continue;
            }
            UserBadge current = held.get(badge.getId());
            boolean met = rule.get().isMet(facts);
            if (met && current == null) {
                UserBadge row = new UserBadge();
                row.setId(UUID.randomUUID());
                row.setUserId(userId);
                row.setBadgeId(badge.getId());
                row.setGrantedAt(now);
                userBadges.save(row);
            } else if (!met && current != null) {
                current.setRevokedAt(now);
                userBadges.save(current);
            }
        }
    }

    /** Liệt kê huy hiệu của ứng viên: đang có trước, rồi theo thời điểm cấp mới nhất trước. */
    @Transactional(readOnly = true)
    public List<BadgeView> list(UUID userId, boolean includeRevoked) {
        Map<UUID, Badge> byId = new HashMap<>();
        badges.findAll().forEach(b -> byId.put(b.getId(), b));
        List<UserBadge> rows = new ArrayList<>(includeRevoked
                ? userBadges.findAllByUserId(userId)
                : userBadges.findAllByUserIdAndRevokedAtIsNull(userId));
        rows.removeIf(r -> !byId.containsKey(r.getBadgeId()));
        rows.sort(Comparator.comparing((UserBadge r) -> r.getRevokedAt() != null)
                .thenComparing(UserBadge::getGrantedAt, Comparator.reverseOrder()));
        return rows.stream().map(r -> {
            Badge badge = byId.get(r.getBadgeId());
            String condition = parser.parse(badge.getRule()).map(BadgeRule::describe).orElse(UNSUPPORTED_CONDITION);
            return mapper.toView(badge, r, condition);
        }).toList();
    }

    private BadgeFacts buildFacts(UUID userId) {
        Map<UUID, String> codeById = new HashMap<>();
        for (Skill skill : skills.findAll()) {
            codeById.put(skill.getId(), skill.getCode().toUpperCase(Locale.ROOT));
        }
        Map<String, Set<EvidenceSource>> sources = new HashMap<>();
        for (SkillEvidence e : evidences.findAllByUserId(userId)) {
            String code = codeById.get(e.getSkillId());
            if (code != null && e.isVerified() && e.getSource() != EvidenceSource.SELF) {
                sources.computeIfAbsent(code, k -> EnumSet.noneOf(EvidenceSource.class)).add(e.getSource());
            }
        }
        Map<String, BigDecimal> verified = new HashMap<>();
        for (SkillScore s : scores.findAllByIdUserId(userId)) {
            String code = codeById.get(s.getId().getSkillId());
            if (code != null && s.getVerifiedScore() != null) {
                verified.put(code, s.getVerifiedScore());
            }
        }
        Set<String> codes = new HashSet<>(sources.keySet());
        codes.addAll(verified.keySet());
        Map<String, SkillFact> facts = new HashMap<>();
        for (String code : codes) {
            facts.put(code, new SkillFact(verified.get(code), sources.getOrDefault(code, Set.of()).size()));
        }
        List<BigDecimal> finals = internships.findAllByUserId(userId).stream()
                .map(Internship::getFinalScore).filter(v -> v != null).toList();
        return new BadgeFacts(facts, finals);
    }
}
