package com.rikkei.jobs.company;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.InvitationClient;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: tìm ứng viên công khai hợp với một JD, sắp theo điểm khớp. */
class JobCandidateSearchApiTest extends CompanyApiTestSupport {

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SQL = UUID.fromString("00000000-0000-0000-0001-000000000003");

    @Autowired com.rikkei.jobs.company.repository.ShortlistRepository shortlists;
    @Autowired com.rikkei.jobs.company.service.impl.CandidateScoreWarmer warmer;

    private Company company;
    private Job job;

    @BeforeEach
    void seed() {
        company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        job = saveJob(company.getId(), JobStatus.APPROVED);
        jobSkills.save(jobSkill(job.getId(), JAVA, true, 70));
        when(skillCatalog.skills(anyString())).thenReturn(List.of(
            new CatalogSkill(JAVA, "JAVA", "Java"), new CatalogSkill(SQL, "SQL", "SQL")));
        when(applications.hasApplied(any(), any(), anyString())).thenReturn(false);
        when(publicCandidates.search(any(), any(), anyString()))
            .thenReturn(new PublicCandidateClient.Result(List.of(), false));
    }

    private JobSkill jobSkill(UUID jobId, UUID skillId, boolean required, int minScore) {
        JobSkill skill = new JobSkill();
        skill.setJobId(jobId);
        skill.setSkillId(skillId);
        skill.setRequired(required);
        skill.setMinScore(minScore);
        return skill;
    }

    private PublicCandidateClient.Candidate candidate(String name, Map<UUID, BigDecimal> scores) {
        return new PublicCandidateClient.Candidate(UUID.randomUUID(), name, "/avatars/a.png",
            "Fresher Java", "IOC", "K62-CNTT", scores);
    }

    private void candidatesAre(boolean truncated, PublicCandidateClient.Candidate... items) {
        when(publicCandidates.search(any(), any(), anyString()))
            .thenReturn(new PublicCandidateClient.Result(List.of(items), truncated));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get("/jobs/" + job.getId() + "/candidates" + query)
            .header("Authorization", "Bearer " + token(HR1, Role.HR)));
    }

    @Autowired com.rikkei.jobs.company.repository.CandidateIndexRepository candidateIndex;

    @Test
    void scoringReadsOnlySkillsFromTheCurrentJobWithoutDroppingOtherSkills() throws Exception {
        var person = candidate("An", Map.of(JAVA, new BigDecimal("85"), SQL, new BigDecimal("95")));
        candidatesAre(false, person);
        search("").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        var ids = List.of(person.userId());
        org.assertj.core.api.Assertions.assertThat(candidateIndex.verifiedScores(ids, List.of(JAVA)).get(person.userId()))
            .containsOnlyKeys(JAVA);
        org.assertj.core.api.Assertions.assertThat(candidateIndex.verifiedScores(ids, List.of(SQL)).get(person.userId()))
            .containsOnlyKeys(SQL);
        org.assertj.core.api.Assertions.assertThat(candidateIndex.verifiedScores(ids, List.of())).isEmpty();
    }

    @Test
    void sortsByMatchScoreDescending() throws Exception {
        candidatesAre(false,
            candidate("Thấp", Map.of(JAVA, new BigDecimal("70"))),
            candidate("Cao", Map.of(JAVA, new BigDecimal("95"))));

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.items[0].fullName").value("Cao"))
            .andExpect(jsonPath("$.items[1].fullName").value("Thấp"));
    }

    @Test
    void filtersByMinScore() throws Exception {
        candidatesAre(false,
            candidate("Đủ", Map.of(JAVA, new BigDecimal("95"))),
            candidate("Chưa đủ", Map.of(JAVA, new BigDecimal("20"))));

        search("?minScore=70").andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("Đủ"));
    }

    @Test
    void paginatesAfterSorting() throws Exception {
        candidatesAre(false,
            candidate("A", Map.of(JAVA, new BigDecimal("95"))),
            candidate("B", Map.of(JAVA, new BigDecimal("80"))),
            candidate("C", Map.of(JAVA, new BigDecimal("70"))));

        search("?page=2&size=1").andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.page").value(2))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("B"));
    }

    @Test
    void carriesMatchExplanation() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].matchScore").value(100))
            .andExpect(jsonPath("$.items[0].belowMinimum").value(false))
            .andExpect(jsonPath("$.items[0].met[0].skill").value("Java"))
            .andExpect(jsonPath("$.items[0].className").value("K62-CNTT"));
    }

    @Test
    void neverReturnsContactFields() throws Exception {
        var applied = candidate("An", Map.of(JAVA, new BigDecimal("95")));
        candidatesAre(false, applied);
        when(invitations.invitability(any(), anyString())).thenReturn(new InvitationClient.InvitabilityResult(
            Map.of(applied.userId(), new InvitationClient.Invitability(false, "ALREADY_APPLIED", true)), false));
        search("").andExpect(status().isOk());
        warmer.warmPendingJobs();
        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(applied.userId().toString()))
            .andExpect(jsonPath("$.items[0].applied").value(true))
            .andExpect(jsonPath("$.items[0].email").doesNotExist())
            .andExpect(jsonPath("$.items[0].phone").doesNotExist())
            .andExpect(content().string(Matchers.not(Matchers.containsString("\"email\""))))
            .andExpect(content().string(Matchers.not(Matchers.containsString("\"phone\""))));
        for (String table : List.of("candidate_index", "match_scores")) {
            var rows = jdbc.queryForList("select * from company." + table);
            org.assertj.core.api.Assertions.assertThat(rows).isNotEmpty();
            org.assertj.core.api.Assertions.assertThat(rows.toString()).doesNotContain("email", "phone", "@example.test");
        }
    }

    @Test
    void flagsShortlistedAndApplied() throws Exception {
        var one = candidate("Quan tâm", Map.of(JAVA, new BigDecimal("95")));
        var two = candidate("Đã nộp", Map.of(JAVA, new BigDecimal("90")));
        candidatesAre(false, one, two);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/jobs/" + job.getId() + "/shortlist/" + one.userId())
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isCreated());
        // applied giờ đến từ một lời gọi invitability cho cả trang, không phải một lời gọi mỗi ứng viên.
        when(invitations.invitability(any(), anyString())).thenReturn(
            new InvitationClient.InvitabilityResult(
                Map.of(two.userId(), new InvitationClient.Invitability(false, "ALREADY_APPLIED", true)), false));

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[?(@.fullName=='Quan tâm')].shortlisted").value(true))
            .andExpect(jsonPath("$.items[?(@.fullName=='Đã nộp')].applied").value(true))
            .andExpect(jsonPath("$.items[?(@.fullName=='Đã nộp')].shortlisted").value(false));
    }

    /** Giấu người đã nộp đơn đi sẽ khiến danh sách trông như đang thiếu người. */
    @Test
    void appliedCandidateStillListed() throws Exception {
        var applied = candidate("Đã nộp", Map.of(JAVA, new BigDecimal("95")));
        candidatesAre(false, applied);
        when(invitations.invitability(any(), anyString())).thenReturn(
            new InvitationClient.InvitabilityResult(
                Map.of(applied.userId(), new InvitationClient.Invitability(false, "ALREADY_APPLIED", true)), false));

        search("").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void jobWithoutSkillsReturnsNoSkills() throws Exception {
        Job bare = saveJob(company.getId(), JobStatus.APPROVED);

        mvc.perform(get("/jobs/" + bare.getId() + "/candidates")
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.noSkills").value(true))
            .andExpect(jsonPath("$.total").value(0));
    }

    /** NT-16: đọc từ bộ đệm có phân trang nên không còn trần ứng viên; truncated luôn false. */
    @Test
    void truncatedIsAlwaysFalse() throws Exception {
        candidatesAre(true, candidate("An", Map.of(JAVA, new BigDecimal("95"))));

        search("").andExpect(status().isOk()).andExpect(jsonPath("$.truncated").value(false))
            .andExpect(jsonPath("$.total").value(1));
    }

    /** Review Focus 4: tham số lọc rác không được thành 500. */
    @Test
    void negativeMinScoreIs400() throws Exception {
        search("?minScore=-1").andExpect(status().isBadRequest());
    }

    @Test
    void minScoreOver100Is400() throws Exception {
        search("?minScore=101").andExpect(status().isBadRequest());
    }

    /** Kỹ năng không tồn tại không phải lỗi; không ai có kỹ năng đó nên trang rỗng (lọc thật trong SQL, NT-16). */
    @Test
    void unknownSkillIdGivesEmptyPageNotError() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));

        search("?skillIds=" + UUID.randomUUID()).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(0));
    }

    /** Chọn kỹ năng JD yêu cầu thì phải đạt điểm tối thiểu của JD; chọn nhiều kỹ năng thì phải đạt tất cả. */
    @Test
    void skillFilterRequiresJdMinimumAndAllSelectedSkills() throws Exception {
        candidatesAre(false,
            candidate("Đủ cả hai", Map.of(JAVA, new BigDecimal("80"), SQL, new BigDecimal("60"))),
            candidate("Java chưa đủ", Map.of(JAVA, new BigDecimal("50"), SQL, new BigDecimal("60"))),
            candidate("Chỉ Java", Map.of(JAVA, new BigDecimal("90"))));

        // JD yêu cầu Java tối thiểu 70: người có Java 50 không được tính là "đạt Java".
        search("?minScore=0&skillIds=" + JAVA).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.items[*].fullName",
                org.hamcrest.Matchers.containsInAnyOrder("Đủ cả hai", "Chỉ Java")));
        search("?minScore=0&skillIds=" + JAVA + "," + SQL).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("Đủ cả hai"));
    }

    @Test
    void filtersBySkillHeldByCandidate() throws Exception {
        candidatesAre(false,
            candidate("Có SQL", Map.of(JAVA, new BigDecimal("80"), SQL, new BigDecimal("60"))),
            candidate("Không SQL", Map.of(JAVA, new BigDecimal("95"))));

        search("?skillIds=" + SQL).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("Có SQL"));
    }

    @Test
    void duplicateSkillIdsAreDeduped() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));

        search("?skillIds=" + JAVA + "," + JAVA).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1));
    }

    /** Review #3: page quá lớn làm (page-1)*size tràn kiểu int rồi subList ném ra 500. */
    @Test
    void hugePageNumberIsEmptyNot500() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));

        search("?page=30000000&size=50").andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0))
            .andExpect(jsonPath("$.total").value(1));
    }

    /** Review #4: hỏi "ai đã nộp đơn" một lần cho cả trang, không một lần cho mỗi ứng viên. */
    @Test
    void appliedComesFromBatchedInvitabilityNotPerCandidate() throws Exception {
        var one = candidate("Đã nộp", Map.of(JAVA, new BigDecimal("95")));
        candidatesAre(false, one);
        when(invitations.invitability(any(), anyString())).thenReturn(
            new InvitationClient.InvitabilityResult(
                Map.of(one.userId(), new InvitationClient.Invitability(false, "ALREADY_APPLIED", true)), false));

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].applied").value(true))
            .andExpect(jsonPath("$.items[0].invitable").value(false));

        org.mockito.Mockito.verify(applications, org.mockito.Mockito.never())
            .hasApplied(any(), any(), anyString());
    }

    /** Review #6: hạn mức của JD là chuyện của JD, nói thẳng để HR khỏi viết 50 ký tự rồi mới bị từ chối. */
    @Test
    void quotaFullShowsOnEveryCard() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));
        when(invitations.invitability(any(), anyString()))
            .thenReturn(new InvitationClient.InvitabilityResult(Map.of(), true));

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].invitable").value(false))
            .andExpect(jsonPath("$.items[0].invitableReason").value("QUOTA_FULL"));
    }

    /** NT-16: bắt buộc phân trang, size tối đa 50. */
    @Test
    void sizeOver50Is400() throws Exception {
        search("?size=51").andExpect(status().isBadRequest());
        search("?size=50").andExpect(status().isOk());
    }

    // ---------- NT-16: tìm theo chữ, bộ đệm điểm khớp, đo thời gian ----------

    @Test
    void searchesNameAndHeadlineIgnoringCaseAndAccents() throws Exception {
        candidatesAre(false,
            candidate("Nguyễn Văn An", Map.of(JAVA, new BigDecimal("95"))),
            candidate("Trần Thị Bình", Map.of(JAVA, new BigDecimal("90"))));

        search("?q=nguyen van").andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("Nguyễn Văn An"));
        // headline của mọi ứng viên mẫu là "Fresher Java"
        search("?q=FRESHER").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        search("?q=100%").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void queryLongerThan100Is400() throws Exception {
        search("?q=" + "a".repeat(101)).andExpect(status().isBadRequest());
    }

    /** Tiêu chí NT-16: đổi kỹ năng JD thì lần tìm sau điểm khớp cập nhật đúng. */
    @Test
    void jobSkillChangeIsReflectedOnNextSearch() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"), SQL, new BigDecimal("30"))));
        search("").andExpect(status().isOk()).andExpect(jsonPath("$.items[0].matchScore").value(100));

        // Như JobServiceImpl khi HR sửa kỹ năng JD: thay kỹ năng rồi đánh dấu stale cả JD.
        jobSkills.deleteAll(jobSkills.findByJobId(job.getId()));
        jobSkills.save(jobSkill(job.getId(), SQL, true, 60));
        jdbc.update("update company.match_scores set stale = true where job_id = ?", job.getId());

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].matchScore").value(50))
            .andExpect(jsonPath("$.items[0].missing[0].skill").value("SQL"));
    }

    /** Điểm kỹ năng của ứng viên đổi: chỉ dòng của người đó được tính lại, các dòng khác giữ nguyên. */
    @Test
    void onlyChangedCandidateIsRecomputed() throws Exception {
        var first = candidate("An", Map.of(JAVA, new BigDecimal("95")));
        var second = candidate("Bình", Map.of(JAVA, new BigDecimal("35")));
        candidatesAre(false, first, second);
        search("").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        var before = computedAt(second.userId());

        // Lần đồng bộ sau chỉ báo "An thay đổi": điểm Java tụt còn 35.
        org.mockito.Mockito.doReturn(new PublicCandidateClient.Changes(List.of(
            new PublicCandidateClient.Change(first.userId(), java.time.Instant.now(), true, "An", null, "Fresher Java",
                "IOC", "K62-CNTT", Map.of(JAVA, new BigDecimal("35")))), false))
            .when(publicCandidates).changes(any(), any(), anyString());

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].matchScore").value(50))
            .andExpect(jsonPath("$.items[1].matchScore").value(50));
        org.assertj.core.api.Assertions.assertThat(computedAt(second.userId())).isEqualTo(before);
    }

    /** Ứng viên gỡ hồ sơ xuống thì biến khỏi kết quả ở lần tìm sau. */
    @Test
    void withdrawnCandidateDisappears() throws Exception {
        var one = candidate("An", Map.of(JAVA, new BigDecimal("95")));
        candidatesAre(false, one, candidate("Bình", Map.of(JAVA, new BigDecimal("90"))));
        search("").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));

        org.mockito.Mockito.doReturn(new PublicCandidateClient.Changes(List.of(
            new PublicCandidateClient.Change(one.userId(), java.time.Instant.now(), false, null, null, null, null, null,
                Map.of())), false))
            .when(publicCandidates).changes(any(), any(), anyString());

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("Bình"));
    }

    /** Đã có bản sao mà profile-service lỗi: vẫn trả kết quả từ bản sao thay vì 503. */
    @Test
    void profileDownAfterFirstSyncServesCachedCandidates() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));
        search("").andExpect(status().isOk());

        org.mockito.Mockito.doThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE))
            .when(publicCandidates).changes(any(), any(), anyString());
        search("").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    }

    /** Tác vụ nền tính sẵn điểm khớp cho JD đang tuyển; JD nháp thì không. */
    @Test
    void warmerPrecomputesScoresForApprovedJobsOnly() throws Exception {
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))),
            candidate("Bình", Map.of(JAVA, new BigDecimal("40"))));
        Job other = saveJob(company.getId(), JobStatus.APPROVED);
        jobSkills.save(jobSkill(other.getId(), JAVA, true, 70));
        Job draft = saveJob(company.getId(), JobStatus.DRAFT);
        jobSkills.save(jobSkill(draft.getId(), JAVA, true, 70));
        // Lần tìm này đồng bộ bản sao và chỉ tính cho JD đang tìm.
        search("").andExpect(status().isOk());
        when(skillCatalog.skills(org.mockito.ArgumentMatchers.isNull()))
            .thenReturn(List.of(new CatalogSkill(JAVA, "JAVA", "Java")));
        org.assertj.core.api.Assertions.assertThat(rows(other.getId())).isZero();

        warmer.warmPendingJobs();

        org.assertj.core.api.Assertions.assertThat(rows(other.getId())).isEqualTo(2);
        org.assertj.core.api.Assertions.assertThat(rows(draft.getId())).isZero();
        // Chạy lại khi không còn gì để tính thì không làm gì.
        org.assertj.core.api.Assertions.assertThat(warmer.warmPendingJobs()).isZero();
    }

    private int rows(UUID jobId) {
        Integer count = jdbc.queryForObject(
            "select count(*) from company.match_scores where job_id = ? and stale = false", Integer.class, jobId);
        return count == null ? 0 : count;
    }

    @Test
    void responseCarriesResponseTimeHeader() throws Exception {
        search("").andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("X-Response-Time", org.hamcrest.Matchers.matchesPattern("\\d+ms")));
    }

    private java.time.Instant computedAt(UUID userId) {
        return jdbc.queryForObject("select computed_at from company.match_scores where job_id = ? and user_id = ?",
            java.sql.Timestamp.class, job.getId(), userId).toInstant();
    }

    @Test
    void searchAllowedForDraftJob() throws Exception {
        Job draft = saveJob(company.getId(), JobStatus.DRAFT);
        jobSkills.save(jobSkill(draft.getId(), JAVA, true, 70));
        candidatesAre(false, candidate("An", Map.of(JAVA, new BigDecimal("95"))));

        mvc.perform(get("/jobs/" + draft.getId() + "/candidates")
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void otherCompanyJobIs404() throws Exception {
        Company other = saveCompany("1000000002", CompanyStatus.ACTIVE);
        linkHr(HR2, other.getId());

        mvc.perform(get("/jobs/" + job.getId() + "/candidates")
                .header("Authorization", "Bearer " + token(HR2, Role.HR)))
            .andExpect(status().isNotFound());
    }

    @Test
    void profileDownIs503() throws Exception {
        when(publicCandidates.search(any(), any(), anyString()))
            .thenThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE));

        search("").andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void candidateTokenIs403() throws Exception {
        mvc.perform(get("/jobs/" + job.getId() + "/candidates")
                .header("Authorization", "Bearer " + token(UUID.randomUUID(), Role.CANDIDATE)))
            .andExpect(status().isForbidden());
    }

    /** Danh sách quan tâm cũng là thẻ ứng viên đầy đủ, dùng lại cùng bộ làm giàu. */
    @Test
    void shortlistReturnsFullCards() throws Exception {
        var one = candidate("Quan tâm", Map.of(JAVA, new BigDecimal("95")));
        candidatesAre(false, one);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/jobs/" + job.getId() + "/shortlist/" + one.userId())
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isCreated());

        mvc.perform(get("/jobs/" + job.getId() + "/shortlist")
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].fullName").value("Quan tâm"))
            .andExpect(jsonPath("$.items[0].matchScore").value(100))
            .andExpect(jsonPath("$.items[0].shortlisted").value(true));
    }

    @Test
    void stableOrderForEqualScores() throws Exception {
        List<PublicCandidateClient.Candidate> many = new ArrayList<>();
        many.add(candidate("Bình", Map.of(JAVA, new BigDecimal("95"))));
        many.add(candidate("An", Map.of(JAVA, new BigDecimal("95"))));
        when(publicCandidates.search(any(), any(), anyString()))
            .thenReturn(new PublicCandidateClient.Result(many, false));

        search("").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].fullName").value("An"))
            .andExpect(jsonPath("$.items[1].fullName").value("Bình"));
    }
}
