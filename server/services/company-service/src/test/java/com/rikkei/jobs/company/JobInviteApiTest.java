package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.rikkei.jobs.company.entity.JobLevel;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: HR gửi lời mời. company kiểm "có hợp không", recruitment kiểm "có được phép làm phiền không". */
class JobInviteApiTest extends CompanyApiTestSupport {

    /** 17:30Z ngày 28/11/2026 = 00:30 ngày 29/11 ở Hà Nội: biên múi giờ nằm đúng giữa hai mốc. */
    @org.springframework.boot.test.context.TestConfiguration
    static class FixedClock {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        Clock fixedClock() {
            return Clock.fixed(java.time.Instant.parse("2026-11-28T17:30:00Z"), java.time.ZoneOffset.UTC);
        }
    }

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final String MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    @Autowired Clock clock;

    private Company company;
    private Job job;
    private UUID candidate;

    @BeforeEach
    void seed() {
        company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        job = jobWith(JobStatus.APPROVED,
            com.rikkei.jobs.company.util.JobRules.today(clock).plusDays(30));
        candidate = UUID.randomUUID();
        when(skillCatalog.skills(anyString())).thenReturn(List.of(new CatalogSkill(JAVA, "JAVA", "Java")));
        when(applications.hasApplied(any(), any(), anyString())).thenReturn(false);
        when(invitations.create(any(), anyString()))
            .thenReturn(new InvitationClient.Created(UUID.randomUUID(), "SENT"));
        when(invitations.invitability(any(), anyString()))
            .thenReturn(new InvitationClient.InvitabilityResult(Map.of(), false));
        candidateScores(new BigDecimal("95"));
    }

    private Job jobWith(JobStatus status, LocalDate deadline) {
        Job created = saveJob(company.getId(), status);
        created.setDeadline(deadline);
        created.setLevel(JobLevel.JUNIOR);
        created = jobs.save(created);
        JobSkill skill = new JobSkill();
        skill.setJobId(created.getId());
        skill.setSkillId(JAVA);
        skill.setRequired(true);
        skill.setMinScore(70);
        jobSkills.save(skill);
        return created;
    }

    private void candidateScores(BigDecimal java) {
        when(publicCandidates.search(any(), any(), anyString())).thenReturn(
            new PublicCandidateClient.Result(List.of(new PublicCandidateClient.Candidate(
                candidate, "Nguyễn Văn An", null, "Fresher Java", "IOC", "K62-CNTT",
                java == null ? Map.of() : Map.of(JAVA, java))), false));
    }

    private ResultActions invite(UUID jobId, UUID candidateId, String message) throws Exception {
        return mvc.perform(post("/jobs/" + jobId + "/invite/" + candidateId)
            .header("Authorization", "Bearer " + token(HR1, Role.HR))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"message\":\"" + message + "\"}"));
    }

    private ResultActions invite() throws Exception {
        return invite(job.getId(), candidate, MESSAGE);
    }

    @Test
    void invitesWhenMatchAtThreshold() throws Exception {
        candidateScores(new BigDecimal("70"));

        invite().andExpect(status().isCreated())
            .andExpect(jsonPath("$.invitationId").exists())
            .andExpect(jsonPath("$.status").value("SENT"));
    }

    @Test
    void sendsJobSnapshotToRecruitment() throws Exception {
        invite().andExpect(status().isCreated());

        var sent = ArgumentCaptor.forClass(InvitationClient.CreateRequest.class);
        verify(invitations).create(sent.capture(), anyString());
        assertThat(sent.getValue().companyName()).isEqualTo(company.getName());
        assertThat(sent.getValue().jobLevel()).isEqualTo("JUNIOR");
        assertThat(sent.getValue().matchScore()).isEqualTo(100);
        assertThat(sent.getValue().invitedBy()).isEqualTo(HR1);
    }

    @Test
    void lowMatchIs409AndNeverCallsRecruitment() throws Exception {
        candidateScores(new BigDecimal("10"));

        invite().andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_LOW_MATCH"));
        verify(invitations, never()).create(any(), anyString());
    }

    @Test
    void draftJobCannotInvite() throws Exception {
        Job draft = jobWith(JobStatus.DRAFT, com.rikkei.jobs.company.util.JobRules.today(clock).plusDays(30));

        invite(draft.getId(), candidate, MESSAGE).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_JOB_NOT_OPEN"));
        verify(invitations, never()).create(any(), anyString());
    }

    /**
     * Review Focus 2 / Review #9: biên hạn nộp phải tính theo giờ Việt Nam, không theo múi giờ máy chạy test.
     *
     * <p>Mốc dưới đây là 17:30Z ngày 28/11 — tức 00:30 ngày 29/11 ở Hà Nội. Một JD hết hạn 28/11 vì thế đã
     * quá hạn theo giờ Việt Nam dù theo UTC vẫn còn là hôm nay. Test cũ dựng ngày mong đợi bằng đúng biểu
     * thức mà code sản phẩm dùng nên không thể bắt được lỗi múi giờ.
     */
    @Test
    void deadlineBoundaryFollowsVietnamTimeNotUtc() throws Exception {
        Job yesterdayInHanoi = jobWith(JobStatus.APPROVED, LocalDate.of(2026, 11, 28));
        Job todayInHanoi = jobWith(JobStatus.APPROVED, LocalDate.of(2026, 11, 29));

        invite(yesterdayInHanoi.getId(), candidate, MESSAGE).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_JOB_NOT_OPEN"));
        invite(todayInHanoi.getId(), candidate, MESSAGE).andExpect(status().isCreated());
    }

    @Test
    void messageTooShortIs400AndNeverCallsRecruitment() throws Exception {
        invite(job.getId(), candidate, "Quá ngắn").andExpect(status().isBadRequest());
        verify(invitations, never()).create(any(), anyString());
    }

    /** Review Focus 1: 50 ký tự tiếng Việt có dấu là hơn 50 byte UTF-8; đếm theo byte sẽ chặn oan. */
    @Test
    void vietnameseMessageAt50CharsIs201() throws Exception {
        String fifty = "Chào bạn, hồ sơ của bạn rất hợp với vị trí này nhé";
        assertThat(fifty.codePointCount(0, fifty.length())).isEqualTo(50);

        invite(job.getId(), candidate, fifty).andExpect(status().isCreated());
    }

    @Test
    void notAcceptingIs409WithNeutralMessage() throws Exception {
        when(invitations.create(any(), anyString()))
            .thenThrow(new CompanyException(CompanyErrorCode.INVITE_NOT_ACCEPTING));

        invite().andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_NOT_ACCEPTING"))
            .andExpect(jsonPath("$.message").value("Ứng viên hiện không nhận lời mời"));
    }

    @Test
    void quotaFullIs409() throws Exception {
        when(invitations.create(any(), anyString()))
            .thenThrow(new CompanyException(CompanyErrorCode.INVITE_QUOTA_FULL));

        invite().andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_QUOTA_FULL"));
    }

    @Test
    void alreadyAppliedIs409() throws Exception {
        when(applications.hasApplied(eq(job.getId()), eq(candidate), anyString())).thenReturn(true);

        invite().andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_ALREADY_APPLIED"));
        verify(invitations, never()).create(any(), anyString());
    }

    /** Ứng viên đã gỡ công khai hồ sơ: HR có thể còn giữ userId từ lần tìm trước. */
    @Test
    void nonPublicCandidateIs404() throws Exception {
        when(publicCandidates.search(any(), any(), anyString()))
            .thenReturn(new PublicCandidateClient.Result(List.of(), false));

        invite().andExpect(status().isNotFound());
        verify(invitations, never()).create(any(), anyString());
    }

    @Test
    void otherCompanyJobIs404() throws Exception {
        Company other = saveCompany("1000000002", CompanyStatus.ACTIVE);
        linkHr(HR2, other.getId());

        mvc.perform(post("/jobs/" + job.getId() + "/invite/" + candidate)
                .header("Authorization", "Bearer " + token(HR2, Role.HR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"" + MESSAGE + "\"}"))
            .andExpect(status().isNotFound());
    }

    /**
     * DN-07 đổi quy tắc toàn hệ thống: HR của công ty bị khoá nhận 401 ACCOUNT_DISABLED ở MỌI endpoint,
     * do HrLockedFilter chặn trước khi vào controller. Nhánh 403 COMPANY_LOCKED trong service vẫn giữ
     * làm lớp phòng thủ thứ hai, nhưng qua HTTP thì không ai chạm tới nó nữa.
     */
    @Test
    void lockedCompanyIs401() throws Exception {
        company.setStatus(CompanyStatus.LOCKED);
        companies.save(company);

        invite().andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void searchCardCarriesInvitability() throws Exception {
        when(invitations.invitability(any(), anyString())).thenReturn(
            new InvitationClient.InvitabilityResult(
                Map.of(candidate, new InvitationClient.Invitability(false, "NOT_ACCEPTING", false)), false));

        mvc.perform(get("/jobs/" + job.getId() + "/candidates")
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].invitable").value(false))
            .andExpect(jsonPath("$.items[0].invitableReason").value("NOT_ACCEPTING"));
    }

    /** Hỏi recruitment chỉ cho những người đang hiện trên trang, không cho cả tập vừa tính điểm. */
    @Test
    void invitabilityCalledForPageOnly() throws Exception {
        List<PublicCandidateClient.Candidate> many = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            many.add(new PublicCandidateClient.Candidate(UUID.randomUUID(), "Ứng viên " + i, null, null,
                "IOC", "K62", Map.of(JAVA, new BigDecimal("95"))));
        }
        when(publicCandidates.search(any(), any(), anyString()))
            .thenReturn(new PublicCandidateClient.Result(many, false));

        mvc.perform(get("/jobs/" + job.getId() + "/candidates?size=20")
            .header("Authorization", "Bearer " + token(HR1, Role.HR))).andExpect(status().isOk());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<InvitationClient.InvitabilityRequest> asked =
            ArgumentCaptor.forClass(InvitationClient.InvitabilityRequest.class);
        verify(invitations).invitability(asked.capture(), anyString());
        assertThat(asked.getValue().userIds()).hasSize(20);
    }

    @Test
    void recruitmentDownIs503() throws Exception {
        when(invitations.create(any(), anyString()))
            .thenThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE));

        invite().andExpect(status().isServiceUnavailable());
    }

    @Test
    void candidateTokenIs403() throws Exception {
        mvc.perform(post("/jobs/" + job.getId() + "/invite/" + candidate)
                .header("Authorization", "Bearer " + token(UUID.randomUUID(), Role.CANDIDATE))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"" + MESSAGE + "\"}"))
            .andExpect(status().isForbidden());
    }
}
