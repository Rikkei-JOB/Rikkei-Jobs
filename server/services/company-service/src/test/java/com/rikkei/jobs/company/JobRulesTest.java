package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.common.util.RichTextRules;
import com.rikkei.jobs.company.dto.request.JobRequest;
import com.rikkei.jobs.company.dto.request.JobSkillRequest;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobLevel;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobType;
import com.rikkei.jobs.company.entity.WorkMode;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JobRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    private static JobSkillRequest skillReq(UUID id, boolean required) {
        JobSkillRequest s = new JobSkillRequest();
        s.setSkillId(id);
        s.setRequired(required);
        s.setMinScore(50);
        return s;
    }

    private static Job fullJob() {
        Job j = new Job();
        j.setTitle("Backend Java");
        j.setPosition("Backend Developer");
        j.setLevel(JobLevel.JUNIOR);
        j.setType(JobType.FULLTIME);
        j.setQuantity(2);
        j.setCity("Hà Nội");
        j.setWorkMode(WorkMode.HYBRID);
        j.setDeadline(TODAY.plusDays(10));
        j.setDescription("Mô tả");
        return j;
    }

    @Test
    void todayUsesVietnamTime() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-17T23:30:00Z"), ZoneOffset.UTC);
        assertThat(JobRules.today(clock)).isEqualTo(LocalDate.of(2026, 11, 18));

        JobRequest req = new JobRequest();
        req.setDeadline(LocalDate.of(2026, 11, 17));
        assertThat(JobRules.saveErrors(req, JobRules.today(clock))).containsKey("deadline");
        req.setDeadline(LocalDate.of(2026, 11, 18));
        assertThat(JobRules.saveErrors(req, JobRules.today(clock))).doesNotContainKey("deadline");
    }

    @Test
    void salaryMinGreaterThanMaxIsSalaryMaxError() {
        JobRequest req = new JobRequest();
        req.setSalaryMin(20L);
        req.setSalaryMax(10L);
        assertThat(JobRules.saveErrors(req, TODAY)).containsOnlyKeys("salaryMax");
    }

    @Test
    void duplicateSkillIsSkillsError() {
        UUID id = UUID.randomUUID();
        JobRequest req = new JobRequest();
        req.setSkills(List.of(skillReq(id, true), skillReq(id, false)));
        assertThat(JobRules.saveErrors(req, TODAY)).containsOnlyKeys("skills");
    }

    @Test
    void validRequestHasNoErrors() {
        JobRequest req = new JobRequest();
        req.setTitle("JD");
        req.setSalaryMin(10L);
        req.setSalaryMax(10L);
        req.setDeadline(TODAY);
        req.setSkills(List.of(skillReq(UUID.randomUUID(), true), skillReq(UUID.randomUUID(), false)));
        assertThat(JobRules.saveErrors(req, TODAY)).isEmpty();
    }

    @Test
    void submitListsEveryMissingField() {
        Job j = new Job();
        j.setTitle("Chỉ có tiêu đề");
        assertThat(JobRules.submitErrors(j, List.of(), List.of(), TODAY).keySet())
                .isEqualTo(Set.of("position", "level", "type", "quantity", "provinceCodes", "workMode",
                        "deadline", "description", "skills"));
    }

    @Test
    void submitNeedsAtLeastOneProvince() {
        Job j = fullJob();
        JobSkill mandatory = new JobSkill(j.getId(), UUID.randomUUID(), true, 50);
        assertThat(JobRules.submitErrors(j, List.of(mandatory), List.of(), TODAY))
                .containsOnlyKeys("provinceCodes")
                .containsEntry("provinceCodes", "Vui lòng chọn ít nhất một tỉnh/thành");
        assertThat(JobRules.submitErrors(j, List.of(mandatory), null, TODAY)).containsOnlyKeys("provinceCodes");
        assertThat(JobRules.submitErrors(j, List.of(mandatory), List.of("HA_NOI", "DA_NANG"), TODAY)).isEmpty();
    }

    @Test
    void submitErrorOrderKeepsProvinceWhereCityWas() {
        Job j = new Job();
        assertThat(JobRules.submitErrors(j, List.of(), List.of(), TODAY).keySet()).containsExactly(
                "title", "position", "level", "type", "quantity", "provinceCodes", "workMode", "deadline",
                "description", "skills");
    }

    @Test
    void submitNeedsRequiredSkill() {
        Job j = fullJob();
        UUID id = j.getId();
        JobSkill optional = new JobSkill(id, UUID.randomUUID(), false, 50);
        assertThat(JobRules.submitErrors(j, List.of(optional), List.of("HA_NOI"), TODAY)).containsOnlyKeys("skills");
        JobSkill mandatory = new JobSkill(id, UUID.randomUUID(), true, 50);
        assertThat(JobRules.submitErrors(j, List.of(optional, mandatory), List.of("HA_NOI"), TODAY)).isEmpty();
    }

    @Test
    void applicationDeadlineIsNextMidnightInVietnam() {
        assertThat(JobRules.applicationDeadline(LocalDate.of(2026, 12, 31)))
                .isEqualTo(OffsetDateTime.parse("2027-01-01T00:00:00+07:00"));
    }

    @Test
    void saveChecksPlainTextLimitsForRichTextFields() {
        JobRequest atLimit = new JobRequest();
        atLimit.setDescription("<p>" + "a".repeat(5000) + "</p>");
        atLimit.setRequirements("<p>" + "b".repeat(3000) + "</p>");
        atLimit.setBenefits("<p>" + "c".repeat(3000) + "</p>");
        assertThat(JobRules.saveErrors(atLimit, TODAY)).isEmpty();

        JobRequest overLimit = new JobRequest();
        overLimit.setDescription("<p>" + "a".repeat(5001) + "</p>");
        overLimit.setRequirements("b".repeat(3001));
        overLimit.setBenefits("<p>" + "c".repeat(3001) + "</p>");
        assertThat(JobRules.saveErrors(overLimit, TODAY))
                .containsEntry("description", "Tối đa 5000 ký tự")
                .containsEntry("requirements", "Tối đa 3000 ký tự")
                .containsEntry("benefits", "Tối đa 3000 ký tự");
    }

    @Test
    void saveCountsPlainTextNotHtmlTagsAndEnforcesRawCeiling() {
        JobRequest denseHtml = new JobRequest();
        denseHtml.setDescription("<p>" + "<strong>abcd</strong>".repeat(1000) + "</p>");
        assertThat(denseHtml.getDescription().length()).isGreaterThan(5000);
        assertThat(JobRules.saveErrors(denseHtml, TODAY)).isEmpty();

        JobRequest overRaw = new JobRequest();
        overRaw.setDescription("<p>a</p>" + " ".repeat(RichTextRules.MAX_RAW_LENGTH));
        overRaw.setRequirements("<p>b</p>" + " ".repeat(RichTextRules.MAX_RAW_LENGTH));
        overRaw.setBenefits("<p>c</p>" + " ".repeat(RichTextRules.MAX_RAW_LENGTH));
        assertThat(JobRules.saveErrors(overRaw, TODAY))
                .containsEntry("description", "Tối đa 5000 ký tự")
                .containsEntry("requirements", "Tối đa 3000 ký tự")
                .containsEntry("benefits", "Tối đa 3000 ký tự");
    }

    @Test
    void submitRequiresVisiblePlainTextInDescription() {
        for (String emptyHtml : List.of("<p>&nbsp;</p>", "<p>\u00a0</p>", "<p><br></p>", "<p><strong> </strong></p>")) {
            Job j = fullJob();
            j.setDescription(emptyHtml);
            JobSkill mandatory = new JobSkill(j.getId(), UUID.randomUUID(), true, 50);
            assertThat(JobRules.submitErrors(j, List.of(mandatory), List.of("HA_NOI"), TODAY))
                    .containsOnlyKeys("description")
                    .containsEntry("description", "Không được để trống");
        }

        Job validHtmlJob = fullJob();
        validHtmlJob.setDescription("<p>Mô tả</p>");
        JobSkill mandatory = new JobSkill(validHtmlJob.getId(), UUID.randomUUID(), true, 50);
        assertThat(JobRules.submitErrors(validHtmlJob, List.of(mandatory), List.of("HA_NOI"), TODAY)).isEmpty();
    }
}
