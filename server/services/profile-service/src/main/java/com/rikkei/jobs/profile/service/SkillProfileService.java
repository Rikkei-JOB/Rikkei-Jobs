package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.LmsCourseEvidenceRequest;
import com.rikkei.jobs.profile.dto.ManualScoreView;
import com.rikkei.jobs.profile.dto.LmsCourseEvidenceResult;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.dto.SkillProfileView.EvidenceView;
import com.rikkei.jobs.profile.dto.SkillProfileView.SkillInfo;
import com.rikkei.jobs.profile.dto.SourceContributionView;
import com.rikkei.jobs.profile.dto.VerifiedSkillRecord;
import com.rikkei.jobs.profile.dto.MentorSkillRecord;
import com.rikkei.jobs.profile.dto.SelfSkillRequest;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.profile.entity.*;
import com.rikkei.jobs.profile.repository.*;
import com.rikkei.jobs.profile.entity.admin.ScoreAdjustment;
import com.rikkei.jobs.profile.mapper.ScoreAdjustmentMapper;
import com.rikkei.jobs.profile.repository.admin.ScoreAdjustmentRepository;
import com.rikkei.jobs.profile.repository.admin.ScoreWeightRepository;
import com.rikkei.jobs.profile.service.CompositeScoreCalculator.SourceEvidence;
import com.rikkei.jobs.profile.service.badge.BadgeService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.Clock;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Calculation/import business logic; HTTP access is checked by SkillProfileAccessService. */
@Service
@Transactional(readOnly = true)
public class SkillProfileService {
    private final SkillRepository skills;
    private final SkillMappingRepository mappings;
    private final SkillEvidenceRepository evidences;
    private final SkillScoreRepository scores;
    private final ScoreWeightRepository scoreWeights;
    private final CompositeScoreCalculator composite;
    private final Clock clock;
    private final ExternalSkillRecordRepository external;
    private final SkillProfileStateRepository states;
    private final ScoreAdjustmentRepository adjustments;
    private final ScoreAdjustmentMapper adjustmentMapper;
    private final SkillScoreCalculator calculator;
    private final BadgeService badges;

    public SkillProfileService(SkillRepository skills, SkillMappingRepository mappings,
                               SkillEvidenceRepository evidences, SkillScoreRepository scores,
                               ScoreWeightRepository scoreWeights, CompositeScoreCalculator composite,
                               @Qualifier("skillProfileClock") Clock clock,
                               ExternalSkillRecordRepository external, SkillProfileStateRepository states,
                               ScoreAdjustmentRepository adjustments, ScoreAdjustmentMapper adjustmentMapper,
                               SkillScoreCalculator calculator, BadgeService badges) {
        this.skills = skills;
        this.mappings = mappings;
        this.evidences = evidences;
        this.scores = scores;
        this.scoreWeights = scoreWeights;
        this.composite = composite;
        this.clock = clock;
        this.external = external;
        this.states = states;
        this.adjustments = adjustments;
        this.adjustmentMapper = adjustmentMapper;
        this.calculator = calculator;
        this.badges = badges;
    }

    /** Incremental import: absent records are retained; corrections use the same stable sourceRef. */
    @Transactional
    public List<SkillProfileView> importVerifiedRecords(UUID userId, List<VerifiedSkillRecord> records) {
        requireUser(userId);
        if (records == null || records.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Verified records must not contain null");
        }
        lockProfile(userId);
        applyRecords(userId, records, Map.of());
        return recomputeFromEvidences(userId);
    }

    /** Thay thế cả nhóm bằng chứng MENTOR của một phiếu đánh giá (sourceRef bắt đầu bằng evaluationRef + ":"). */
    @Transactional
    public List<SkillProfileView> importMentorEvidence(UUID userId, String evaluationRef,
                                                       List<MentorSkillRecord> records) {
        requireUser(userId);
        if (evaluationRef == null || evaluationRef.isBlank() || records == null
                || records.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("Phiếu đánh giá hoặc danh sách bằng chứng không hợp lệ.");
        }
        String prefix = evaluationRef + ":";
        Map<String, UUID> skillByCode = skills.findAll().stream()
                .collect(Collectors.toMap(Skill::getCode, Skill::getId));
        Set<EvidenceKey> seen = new HashSet<>();
        for (MentorSkillRecord r : records) {
            UUID skillId = r.skillCode() == null ? null : skillByCode.get(r.skillCode());
            if (skillId == null) {
                throw new BadRequestException("Mã kỹ năng không tồn tại: " + r.skillCode());
            }
            if (r.score() == null || r.weight() == null || r.recordedAt() == null || r.title() == null
                    || r.sourceRef() == null || !r.sourceRef().startsWith(prefix)) {
                throw new BadRequestException("Bằng chứng mentor thiếu dữ liệu hoặc sourceRef không thuộc phiếu đánh giá.");
            }
            if (!seen.add(new EvidenceKey(skillId, EvidenceSource.MENTOR, r.sourceRef()))) {
                throw new BadRequestException("Bằng chứng mentor bị lặp: " + r.sourceRef());
            }
        }
        lockProfile(userId);
        evidences.deleteAll(evidences.findAllByUserId(userId).stream()
                .filter(e -> e.getSource() == EvidenceSource.MENTOR && e.getSourceRef().startsWith(prefix))
                .toList());
        evidences.flush(); // Xoá khoá cũ trước khi chèn lại cùng (user, skill, source, sourceRef).
        List<SkillEvidence> created = new ArrayList<>();
        for (MentorSkillRecord r : records) {
            SkillEvidence e = new SkillEvidence();
            e.setUserId(userId);
            e.setSkillId(skillByCode.get(r.skillCode()));
            e.setSource(EvidenceSource.MENTOR);
            e.setSourceRef(r.sourceRef());
            e.setTitle(r.title());
            e.setScore(r.score());
            e.setWeight(r.weight());
            e.setRecordedAt(r.recordedAt());
            e.setVerified(true);
            e.setExternalRecordId(null);
            created.add(e);
        }
        evidences.saveAll(created);
        return recomputeFromEvidences(userId);
    }

    /**
     * DT-02: ghi bằng chứng khoá học LMS đã hoàn thành rồi tính lại điểm kỹ năng.
     * Khoá (userId, skillId, LMS, sourceRef) đã có thì cập nhật tại chỗ (giữ id vì data_reports.evidence_id tham chiếu).
     */
    @Transactional
    public LmsCourseEvidenceResult importLmsCourseEvidence(UUID userId, LmsCourseEvidenceRequest request) {
        requireUser(userId);
        if (request == null) {
            throw new BadRequestException("Bằng chứng khoá học không được để trống.");
        }
        if (request.sourceRef() == null || request.sourceRef().isBlank() || !request.sourceRef().startsWith("DT02:")) {
            throw new BadRequestException("sourceRef của bằng chứng khoá học phải bắt đầu bằng DT02:.");
        }
        if (request.title() == null || request.title().isBlank()) {
            throw new BadRequestException("Tiêu đề bằng chứng khoá học không được để trống.");
        }
        if (request.score() == null || request.score().compareTo(BigDecimal.ZERO) < 0
                || request.score().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BadRequestException("Điểm bằng chứng khoá học phải nằm trong khoảng 0 đến 100.");
        }
        if (request.weight() == null || request.weight().signum() <= 0) {
            throw new BadRequestException("Trọng số bằng chứng khoá học phải lớn hơn 0.");
        }
        if (request.recordedAt() == null) {
            throw new BadRequestException("Thời điểm ghi nhận bằng chứng khoá học không được để trống.");
        }
        if (request.skillId() == null || !skills.existsById(request.skillId())) {
            throw new BadRequestException("Kỹ năng không tồn tại: " + request.skillId());
        }
        lockProfile(userId);
        SkillEvidence evidence = evidences.findAllByUserId(userId).stream()
                .filter(e -> e.getSource() == EvidenceSource.LMS
                        && request.skillId().equals(e.getSkillId())
                        && request.sourceRef().equals(e.getSourceRef()))
                .findFirst().orElseGet(SkillEvidence::new);
        evidence.setUserId(userId);
        evidence.setSkillId(request.skillId());
        evidence.setSource(EvidenceSource.LMS);
        evidence.setSourceRef(request.sourceRef());
        evidence.setTitle(request.title());
        evidence.setScore(request.score());
        evidence.setWeight(request.weight());
        evidence.setRecordedAt(request.recordedAt());
        evidence.setVerified(true);
        evidence.setExternalRecordId(null);
        evidences.save(evidence);
        BigDecimal verified = recomputeFromEvidences(userId).stream()
                .filter(view -> request.skillId().equals(view.skill().id()))
                .map(SkillProfileView::verifiedScore)
                .filter(Objects::nonNull)
                .findFirst().orElse(null);
        return new LmsCourseEvidenceResult(request.sourceRef(), verified);
    }

    private Set<EvidenceKey> applyRecords(UUID userId, List<VerifiedSkillRecord> records,
                                          Map<SourceReference, UUID> externalIds) {
        Map<MappingKey, List<SkillMapping>> mappingBySource = mappings.findAll().stream()
                .collect(Collectors.groupingBy(m -> new MappingKey(m.getSource(), m.getSourceCode())));
        Map<EvidenceKey, SkillEvidence> existing = evidences.findAllByUserId(userId).stream()
                .collect(Collectors.toMap(SkillProfileService::key, Function.identity()));
        Map<EvidenceKey, SkillEvidence> changed = new LinkedHashMap<>();

        for (VerifiedSkillRecord record : records) {
            for (SkillMapping mapping : mappingBySource.getOrDefault(
                    new MappingKey(record.source(), record.sourceCode()), List.of())) {
                EvidenceSource source = switch (record.source()) {
                    case LMS -> EvidenceSource.LMS;
                    case EXAM -> EvidenceSource.EXAM;
                    case PM -> EvidenceSource.INTERNSHIP;
                };
                EvidenceKey key = new EvidenceKey(mapping.getSkillId(), source, record.sourceRef());
                SkillEvidence evidence = existing.computeIfAbsent(key, ignored -> new SkillEvidence());
                evidence.setUserId(userId);
                evidence.setSkillId(mapping.getSkillId());
                evidence.setSource(source);
                evidence.setSourceRef(record.sourceRef());
                evidence.setTitle(record.title());
                evidence.setScore(record.score());
                evidence.setWeight(mapping.getWeight());
                evidence.setRecordedAt(record.recordedAt());
                evidence.setVerified(true);
                UUID externalId = externalIds.get(new SourceReference(record.source(), record.sourceRef()));
                if (externalId != null) {
                    evidence.setExternalRecordId(externalId);
                }
                changed.put(key, evidence);
            }
        }
        evidences.saveAll(changed.values());
        return changed.keySet();
    }

    @Transactional
    public List<SkillProfileView> recomputeSkills(UUID userId) {
        requireUser(userId);
        lockProfile(userId);
        List<ExternalSkillRecord> inputs = external.findAllByUserIdAndVerifiedTrue(userId);
        Map<SourceReference, UUID> externalIds = inputs.stream().collect(Collectors.toMap(
                r -> new SourceReference(r.getSource(), r.getSourceRef()), ExternalSkillRecord::getId));
        Set<EvidenceKey> active = applyRecords(userId,
                inputs.stream().map(ExternalSkillRecord::normalized).toList(), externalIds);
        evidences.deleteAll(evidences.findAllByUserId(userId).stream()
                .filter(e -> e.getExternalRecordId() != null && !active.contains(key(e))).toList());
        return recomputeFromEvidences(userId);
    }

    /** NT-12: ADMIN sửa trực tiếp bằng chứng không đến từ nguồn ngoài; khoá hồ sơ rồi tính lại điểm. */
    @Transactional
    public List<SkillProfileView> recomputeScores(UUID userId) {
        requireUser(userId);
        lockProfile(userId);
        return recomputeFromEvidences(userId);
    }

    /** Khoá hồ sơ kỹ năng của ứng viên trong transaction hiện tại (dùng trước khi sửa bằng chứng). */
    @Transactional
    public void lockForUpdate(UUID userId) {
        requireUser(userId);
        lockProfile(userId);
    }

    private List<SkillProfileView> recomputeFromEvidences(UUID userId) {
        Instant now = clock.instant();
        // NT-16: đánh dấu thời điểm đổi điểm kỹ năng (kể cả khi kỹ năng bị xoá hẳn) cho bản sao tìm ứng viên.
        // Mọi đường gọi tới đây đã khoá dòng trạng thái (lockProfile) nên dòng chắc chắn tồn tại.
        states.findById(userId).ifPresent(state -> state.setSkillsChangedAt(now));
        Map<UUID, List<SkillEvidence>> bySkill = evidences.findAllByUserId(userId).stream()
                .collect(Collectors.groupingBy(SkillEvidence::getSkillId));
        Map<UUID, SkillScore> existing = scores.findAllByIdUserId(userId).stream()
                .collect(Collectors.toMap(s -> s.getId().getSkillId(), Function.identity()));
        Set<UUID> skillIds = new HashSet<>(existing.keySet());
        skillIds.addAll(bySkill.keySet());
        // DG-03 M2: điểm chỉnh tay đang hiệu lực (một truy vấn) ghi đè điểm xác thực và bậc.
        Map<UUID, ScoreAdjustment> manual = effectiveAdjustments(userId);
        skillIds.addAll(manual.keySet());
        List<SkillScore> changed = new ArrayList<>();
        // DG-03: đọc trọng số nguồn một lần cho cả lần tính lại.
        Map<EvidenceSource, BigDecimal> weights = currentWeights();

        for (UUID skillId : skillIds) {
            SkillScore score = existing.getOrDefault(skillId, new SkillScore());
            List<SkillEvidence> inputs = bySkill.getOrDefault(skillId, List.of());
            ScoreAdjustment adjustment = manual.get(skillId);
            if (inputs.isEmpty() && score.getSelfScore() == null && adjustment == null) {
                scores.delete(score);
                continue;
            }
            var result = composite.calculate(inputs.stream().map(e -> new SourceEvidence(
                    e.getSource(), e.getScore(), e.getWeight(), e.getRecordedAt(), e.isVerified())).toList(),
                    weights, now);
            score.setId(new SkillScoreId(userId, skillId));
            if (adjustment != null) {
                score.setVerifiedScore(adjustment.getNewScore());
                score.setLevel(calculator.levelOf(adjustment.getNewScore(), BigDecimal.ONE));
            } else {
                score.setVerifiedScore(result.verifiedScore());
                score.setLevel(result.level());
            }
            score.setUpdatedAt(now);
            changed.add(score);
        }
        scores.saveAll(changed);
        // DG-03 M3: đẩy điểm mới xuống DB rồi xét huy hiệu trong cùng giao dịch (đã giữ khoá hồ sơ).
        scores.flush();
        badges.evaluate(userId);
        return getSkills(userId);
    }

    /** Điểm chỉnh tay đang hiệu lực của ứng viên, theo skillId. */
    private Map<UUID, ScoreAdjustment> effectiveAdjustments(UUID userId) {
        return adjustments.findAllByUserIdAndRemovedAtIsNull(userId).stream()
                .collect(Collectors.toMap(ScoreAdjustment::getSkillId, Function.identity(), (a, b) ->
                        a.getCreatedAt().isAfter(b.getCreatedAt()) ? a : b));
    }

    /** Trọng số nguồn hiện hành từ score_weights; nguồn thiếu dòng dùng mặc định 30/20/25/25. */
    private Map<EvidenceSource, BigDecimal> currentWeights() {
        Map<EvidenceSource, BigDecimal> result = new EnumMap<>(EvidenceSource.class);
        result.put(EvidenceSource.LMS, BigDecimal.valueOf(30));
        result.put(EvidenceSource.EXAM, BigDecimal.valueOf(20));
        result.put(EvidenceSource.INTERNSHIP, BigDecimal.valueOf(25));
        result.put(EvidenceSource.MENTOR, BigDecimal.valueOf(25));
        for (var w : scoreWeights.findAll()) {
            try {
                result.put(EvidenceSource.valueOf(w.getSource()), w.getWeight());
            } catch (IllegalArgumentException ignored) {
                // Nguồn lạ trong score_weights: bỏ qua.
            }
        }
        return result;
    }

    public List<SkillInfo> getCatalogue() {
        return skills.findAll().stream()
            .sorted(Comparator.comparing(Skill::getGroup).thenComparing(Skill::getCode))
            .map(s -> new SkillInfo(s.getId(), s.getCode(), s.getName(), s.getGroup(), s.isActive())).toList();
    }

    /** Full replacement of SELF only; verified scores and external evidence remain untouched. */
    @Transactional
    public List<SkillProfileView> replaceSelfSkills(UUID userId, List<SelfSkillRequest> request) {
        requireUser(userId);
        if (request == null || request.stream().anyMatch(Objects::isNull))
            throw new BadRequestException("Danh sách kỹ năng không được chứa giá trị null.");
        Map<UUID, Skill> catalogue = skills.findAll().stream().collect(Collectors.toMap(Skill::getId, Function.identity()));
        Set<UUID> selected = new HashSet<>();
        for (SelfSkillRequest item : request) {
            if (!catalogue.containsKey(item.skillId()) || !selected.add(item.skillId()))
                throw new BadRequestException("Kỹ năng không tồn tại hoặc bị lặp trong danh sách.");
        }
        lockProfile(userId);
        return writeSelfSkillsLocked(userId, request, catalogue);
    }

    /**
     * Gộp tự khai: giữ các kỹ năng tự khai hiện có, ghi đè/thêm theo {@code items}.
     * Dùng chung lõi ghi với {@link #replaceSelfSkills}; không đụng điểm đã xác thực hay bằng chứng nguồn khác.
     */
    @Transactional
    public List<SkillProfileView> mergeSelfSkills(UUID userId, List<SelfSkillRequest> items) {
        requireUser(userId);
        if (items == null || items.stream().anyMatch(Objects::isNull))
            throw new BadRequestException("Danh sách kỹ năng không được chứa giá trị null.");
        Map<UUID, Skill> catalogue = skills.findAll().stream().collect(Collectors.toMap(Skill::getId, Function.identity()));
        Set<UUID> selected = new HashSet<>();
        for (SelfSkillRequest item : items) {
            if (!catalogue.containsKey(item.skillId()) || !selected.add(item.skillId()))
                throw new BadRequestException("Kỹ năng không tồn tại hoặc bị lặp trong danh sách.");
        }
        lockProfile(userId);
        // Đọc sau khoá: điểm tự khai nằm ở skill_scores, kể cả khi không còn bằng chứng SELF.
        Map<UUID, SelfSkillRequest> merged = new LinkedHashMap<>();
        for (SkillScore score : scores.findAllByIdUserId(userId)) {
            if (score.getSelfScore() != null) {
                UUID skillId = score.getId().getSkillId();
                merged.put(skillId, new SelfSkillRequest(skillId, score.getSelfScore()));
            }
        }
        for (SelfSkillRequest item : items) merged.put(item.skillId(), item);
        return writeSelfSkillsLocked(userId, new ArrayList<>(merged.values()), catalogue);
    }

    /** Lõi ghi tự khai; người gọi đã khoá hồ sơ và đã kiểm tra danh sách theo danh mục. */
    private List<SkillProfileView> writeSelfSkillsLocked(UUID userId, List<SelfSkillRequest> request,
                                                         Map<UUID, Skill> catalogue) {
        Set<UUID> selected = request.stream().map(SelfSkillRequest::skillId).collect(Collectors.toSet());
        Instant now = clock.instant();
        List<SkillEvidence> old = evidences.findAllByUserId(userId);
        Map<UUID, SkillScore> existing = scores.findAllByIdUserId(userId).stream()
            .collect(Collectors.toMap(s -> s.getId().getSkillId(), Function.identity()));
        // "Đã khai từ trước" = có bằng chứng SELF hoặc còn self_score sót trong skill_scores (kể cả khi
        // bằng chứng SELF đã bị xoá). Nếu không gộp self_score, một kỹ năng đã tắt còn điểm tự khai cũ sẽ
        // bị guard NT-12 chặn, khiến ứng viên không gửi được dù chỉ chấm các kỹ năng khác (mergeSelfSkills
        // mang kỹ năng đó theo vì self_score != null).
        Set<UUID> previousSelf = old.stream().filter(e -> e.getSource() == EvidenceSource.SELF)
            .map(SkillEvidence::getSkillId).collect(Collectors.toCollection(HashSet::new));
        existing.values().stream().filter(s -> s.getSelfScore() != null)
            .forEach(s -> previousSelf.add(s.getId().getSkillId()));
        // NT-12: kỹ năng đã tắt chỉ được giữ nếu ứng viên đã khai từ trước, không chọn mới được.
        for (SelfSkillRequest item : request) {
            if (!catalogue.get(item.skillId()).isActive() && !previousSelf.contains(item.skillId()))
                throw new BadRequestException("Kỹ năng " + catalogue.get(item.skillId()).getName() + " đã ngừng sử dụng.");
        }
        Set<UUID> nonSelf = old.stream().filter(e -> e.getSource() != EvidenceSource.SELF)
            .map(SkillEvidence::getSkillId).collect(Collectors.toSet());
        evidences.deleteAll(old.stream().filter(e -> e.getSource() == EvidenceSource.SELF).toList());
        evidences.flush(); // Remove old canonical refs before inserting their replacements.
        List<SkillScore> changed = new ArrayList<>();
        for (SkillScore score : existing.values()) {
            UUID skillId = score.getId().getSkillId();
            score.setSelfScore(null);
            score.setUpdatedAt(now);
            if (!selected.contains(skillId) && score.getVerifiedScore() == null && !nonSelf.contains(skillId)) scores.delete(score);
            else changed.add(score);
        }
        List<SkillEvidence> replacements = new ArrayList<>();
        for (SelfSkillRequest item : request) {
            var evidence = new SkillEvidence();
            evidence.setUserId(userId); evidence.setSkillId(item.skillId());
            evidence.setSource(EvidenceSource.SELF); evidence.setSourceRef("self"); evidence.setTitle("Tự khai");
            evidence.setScore(item.selfScore()); evidence.setWeight(BigDecimal.ONE);
            evidence.setRecordedAt(now); evidence.setVerified(false);
            replacements.add(evidence);
            SkillScore score = existing.get(item.skillId());
            if (score == null) {
                score = new SkillScore(); score.setId(new SkillScoreId(userId, item.skillId())); changed.add(score);
            }
            score.setSelfScore(item.selfScore()); score.setUpdatedAt(now);
        }
        evidences.saveAll(replacements);
        scores.saveAll(changed);
        return getSkills(userId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SkillProfileView> getSkills(UUID userId) {
        return getSkills(userId, true);
    }

    /**
     * {@code includeManualReason=false} ẩn lý do chỉnh tay (dành cho người xem công khai không phải chủ hồ sơ/admin);
     * điểm chỉnh tay và các trường khác vẫn giữ nguyên.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SkillProfileView> getSkills(UUID userId, boolean includeManualReason) {
        requireUser(userId);
        // DG-03: đọc trọng số nguồn và mốc thời gian một lần cho cả lần đọc hồ sơ kỹ năng.
        Map<EvidenceSource, BigDecimal> weights = currentWeights();
        Instant now = clock.instant();
        Map<UUID, SkillScore> bySkill = scores.findAllByIdUserId(userId).stream()
                .collect(Collectors.toMap(s -> s.getId().getSkillId(), Function.identity()));
        Map<UUID, List<SkillEvidence>> evidenceBySkill = evidences.findAllByUserId(userId).stream()
                .collect(Collectors.groupingBy(SkillEvidence::getSkillId));
        Set<UUID> skillIds = new HashSet<>(bySkill.keySet());
        skillIds.addAll(evidenceBySkill.keySet());
        Map<UUID, ScoreAdjustment> manual = effectiveAdjustments(userId);
        skillIds.addAll(manual.keySet());
        return skills.findAllById(skillIds).stream()
                .sorted(Comparator.comparing(Skill::getGroup).thenComparing(Skill::getCode))
                .map(skill -> {
                    SkillScore score = bySkill.get(skill.getId());
                    List<SkillEvidence> skillEvidences = evidenceBySkill.getOrDefault(skill.getId(), List.of());
                    List<EvidenceView> details = skillEvidences.stream()
                            .sorted(Comparator.comparing(SkillEvidence::getRecordedAt).reversed()
                                    .thenComparing(e -> e.getSource().name()).thenComparing(SkillEvidence::getSourceRef))
                            .map(e -> new EvidenceView(e.getId(), e.getSource(), e.getTitle(), e.getScore(),
                                    e.getRecordedAt(), e.isVerified())).toList();
                    List<SourceContributionView> sources = composite.calculate(
                            skillEvidences.stream().map(e -> new SourceEvidence(
                                    e.getSource(), e.getScore(), e.getWeight(), e.getRecordedAt(), e.isVerified())).toList(),
                            weights, now).sources();
                    return new SkillProfileView(new SkillInfo(skill.getId(), skill.getCode(),
                            skill.getName(), skill.getGroup(), skill.isActive()), score == null ? null : score.getVerifiedScore(),
                            score == null ? null : score.getSelfScore(), score == null ? null : score.getLevel(), details, sources,
                            adjustmentMapper.toManual(manual.get(skill.getId()), includeManualReason));
                }).toList();
    }

    private static void requireUser(UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("userId is required");
        }
    }

    private void lockProfile(UUID userId) {
        states.ensureExists(userId);
        states.lockByUserId(userId).orElseThrow();
    }

    private static EvidenceKey key(SkillEvidence evidence) {
        return new EvidenceKey(evidence.getSkillId(), evidence.getSource(), evidence.getSourceRef());
    }

    private record MappingKey(MappingSource source, String code) { }
    private record EvidenceKey(UUID skillId, EvidenceSource source, String reference) { }
    private record SourceReference(MappingSource source, String reference) { }
}
