package com.rikkei.jobs.profile.service.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.rikkei.jobs.profile.entity.*;
import com.rikkei.jobs.profile.repository.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** TT-01 projection; callers must hold the NT-05 profile lock in the same transaction. */
@Component @RequiredArgsConstructor @Slf4j
public class InternshipSyncService {
    private static final UUID LEGACY_SEED_ID = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private final InternshipRepository internships;
    private final InternshipTaskRepository tasks;
    private final PortfolioProjectRepository projects;
    private final ExternalSkillRecordRepository external;
    private final CandidateDirectory directory;
    private final ObjectMapper json;

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(UUID userId, List<JsonNode> pm, Instant now) {
        String lmsUserId = directory.find(userId).map(CandidateDirectory.Candidate::lmsUserId).orElseThrow();
        Map<String, Internship> existing = internships.findAllByUserId(userId).stream()
            .collect(Collectors.toMap(Internship::getBatchId, Function.identity()));
        Map<String, ExternalSkillRecord> pmRecords = external.findAllByUserIdAndSourceKeyNotNull(userId).stream()
            .filter(record -> record.getSource() == MappingSource.PM)
            .collect(Collectors.toMap(ExternalSkillRecord::getSourceKey, Function.identity()));
        Set<String> seen = new HashSet<>();
        for (JsonNode item : pm) {
            String batchId = required(item, "batchId", 100);
            if (!seen.add(batchId)) throw invalid("batchId trùng: " + batchId);
            var internship = existing.get(batchId);
            boolean adoptingSeed = internship == null && legacySeedOwner(userId, lmsUserId, batchId)
                && !internships.existsById(LEGACY_SEED_ID);
            if (internship == null) {
                internship = new Internship();
                internship.setId(adoptingSeed ? LEGACY_SEED_ID : UUID.randomUUID());
                internship.setUserId(userId); internship.setBatchId(batchId);
            }
            internship.setBatchName(text(item,"batchName",255));
            internship.setGroupName(text(item,"groupName",255));
            internship.setTopicName(text(item,"topicName",255));
            internship.setTopicCode(text(item,"topicCode",100));
            internship.setMentorEmail(text(item,"mentorEmail",255));
            internship.setStartDate(date(item,"startDate"));
            internship.setEndDate(date(item,"endDate"));
            if (internship.getStartDate()!=null && internship.getEndDate()!=null
                && internship.getEndDate().isBefore(internship.getStartDate())) throw invalid("Khoảng ngày không hợp lệ");
            internship.setFinalScore(score(item,"finalScore"));
            internship.setSyncedAt(now);
            internships.saveAndFlush(internship);
            syncTasks(internship.getId(), item.get("tasks"));
            syncProject(internship, adoptingSeed);
            // Pending or unidentified topics must retire evidence, including a previously finalized record.
            if (internship.getFinalScore()==null || internship.getTopicCode()==null) {
                var record = pmRecords.get(lmsUserId+":"+batchId);
                if (record != null) {
                    record.setVerified(false);
                    record.setPayload(json.convertValue(item, new TypeReference<Map<String,Object>>() {}));
                    record.setSyncedAt(now);
                }
            }
            // Exact old HS-01 candidate1 task seed; never retire unrelated manual/mentor evidence.
            if ("IOC-JB-2026-09".equals(batchId) && "lms-sv-001".equals(lmsUserId)) {
                external.findByUserIdAndSourceAndSourceRef(userId, MappingSource.PM, "IOC-JB-2026-09-task-api")
                    .ifPresent(record -> record.setVerified(false));
            }
        }
    }

    private void syncTasks(UUID internshipId, JsonNode snapshot) {
        if (snapshot==null || !snapshot.isArray()) throw invalid("tasks phải là danh sách đầy đủ");
        Map<String,InternshipTask> existing = tasks.findAllByInternshipId(internshipId).stream()
            .collect(Collectors.toMap(InternshipTask::getExternalTaskId, Function.identity()));
        Set<String> seen = new HashSet<>();
        List<InternshipTask> changed = new ArrayList<>();
        boolean missingIds = false;
        for (JsonNode item : snapshot) {
            String id = text(item,"taskId",100);
            if (id==null) {
                log.warn("Bỏ qua task PM thiếu taskId trong kỳ {}", internshipId);
                missingIds = true;
                continue;
            }
            if (!seen.add(id)) throw invalid("taskId trùng: "+id);
            var task = existing.get(id);
            if (task==null) {
                task = new InternshipTask(); task.setId(UUID.randomUUID());
                task.setInternshipId(internshipId); task.setExternalTaskId(id);
            }
            task.setTitle(required(item,"title",255));
            task.setAcceptedScore(score(item,"acceptedScore"));
            String accepted = text(item,"acceptedAt",100);
            try { task.setAcceptedAt(accepted==null ? null : OffsetDateTime.parse(accepted).toInstant().truncatedTo(ChronoUnit.MICROS)); }
            catch (DateTimeException ex) { throw invalid("acceptedAt không hợp lệ"); }
            changed.add(task);
        }
        // An incomplete identity snapshot cannot authorize deleting previously known tasks.
        if (!missingIds) tasks.deleteAll(existing.values().stream().filter(t -> !seen.contains(t.getExternalTaskId())).toList());
        tasks.saveAll(changed);
    }

    private void syncProject(Internship internship, boolean adoptingSeed) {
        if (internship.getTopicName()==null) return;
        var p = projects.findByUserIdAndInternshipId(internship.getUserId(),internship.getId()).orElse(null);
        if (p==null) {
            p = new PortfolioProject(); p.setUserId(internship.getUserId()); p.setInternshipId(internship.getId());
            p.setSource(PortfolioProject.IOC); p.setVisible(true);
            p.setSortOrder(projects.maxSortOrder(internship.getUserId())+1);
        } else if (adoptingSeed && !Objects.equals(p.getRole(),"Backend Developer")) {
            p.setIocRoleCustomized(true);
        }
        p.setName(internship.getTopicName()); p.setStartDate(internship.getStartDate()); p.setEndDate(internship.getEndDate());
        if (!p.isIocRoleCustomized()) p.setRole(defaultRole(internship.getGroupName()));
        projects.save(p);
    }
    private static String defaultRole(String group) {
        String role = group==null ? "Thực tập sinh" : "Thực tập sinh – "+group;
        return role.length()>255 ? role.substring(0,255) : role;
    }
    private boolean legacySeedOwner(UUID userId, String lmsUserId, String batchId) {
        return "IOC-JB-2026-09".equals(batchId) && "lms-sv-001".equals(lmsUserId)
            && projects.existsByUserIdAndInternshipId(userId,LEGACY_SEED_ID);
    }
    private static String required(JsonNode item, String key, int max) {
        String value=text(item,key,max); if (value==null) throw invalid("Thiếu "+key); return value;
    }
    private static String text(JsonNode item, String key, int max) {
        if (item==null || !item.isObject()) throw invalid("Bản ghi PM phải là object");
        JsonNode value=item.get(key);
        if (value==null || value.isNull()) return null;
        if (!value.isTextual()) throw invalid(key+" phải là chuỗi");
        String text=value.asText().trim();
        if (text.length()>max) throw invalid(key+" quá dài");
        return text.isEmpty() ? null : text;
    }
    private static LocalDate date(JsonNode item,String key) {
        String text=text(item,key,10);
        try { return text==null ? null : LocalDate.parse(text); }
        catch (DateTimeException ex) { throw invalid(key+" không hợp lệ"); }
    }
    private static BigDecimal score(JsonNode item,String key) {
        JsonNode value=item.get(key);
        if (value==null || value.isNull()) return null;
        if (!value.isNumber()) throw invalid(key+" phải là số");
        BigDecimal score=value.decimalValue();
        if (score.signum()<0 || score.compareTo(BigDecimal.TEN)>0 || score.stripTrailingZeros().scale()>12)
            throw invalid(key+" phải thuộc thang 0–10");
        return score;
    }
    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException("PM: "+message); }
}
