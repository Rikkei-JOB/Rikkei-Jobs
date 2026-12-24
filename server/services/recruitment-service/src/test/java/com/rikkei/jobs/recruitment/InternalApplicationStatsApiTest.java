package com.rikkei.jobs.recruitment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: company-service hỏi số đơn theo trạng thái cho từng JD, kèm số lời mời đã gửi. */
class InternalApplicationStatsApiTest extends ApplicationIntegrationSupport {

    private static final String PATH = "/internal/applications/stats";
    private static final String KEY = "dev-internal-key";

    private String hr() {
        return token(UUID.randomUUID(), Role.HR, company);
    }

    private void saveApplication(UUID jobId, ApplicationStatus status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            insert into recruitment.applications
              (id, job_id, user_id, company_id, job_title, company_name, cv_id, cv_snapshot_url,
               cover_letter, status, created_at, updated_at)
            values (?,?,?,?,'Java Developer','Company A',?,'/cv',null,?,?,?)
            """, id, jobId, UUID.randomUUID(), company, UUID.randomUUID(), status.name(),
            Timestamp.from(NOW), Timestamp.from(NOW));
    }

    private void saveInvitation(UUID jobId, InvitationStatus status) {
        jdbc.update("""
            insert into recruitment.job_invitations
              (id, job_id, user_id, company_id, company_name, job_title, job_level, job_deadline,
               message, match_score, status, invited_by, created_at)
            values (?,?,?,?,'Công ty A','Java Developer','JUNIOR',?,
                    'Chào bạn, hồ sơ của bạn rất hợp với vị trí này bên mình, mong bạn xem qua nhé.',
                    78,?,?,?)
            """, UUID.randomUUID(), jobId, UUID.randomUUID(), company, LocalDate.of(2030, 6, 30),
            status.name(), UUID.randomUUID(), Timestamp.from(NOW));
    }

    private ResultActions stats(String jobIds) throws Exception {
        return mvc.perform(get(PATH + "?jobIds=" + jobIds)
            .header("Authorization", hr()).header("X-Internal-Key", KEY));
    }

    @Test
    void countsEveryStatusWithZeros() throws Exception {
        saveApplication(job, ApplicationStatus.SUBMITTED);
        saveApplication(job, ApplicationStatus.SUBMITTED);
        saveApplication(job, ApplicationStatus.INTERVIEW);

        stats(job.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].jobId").value(job.toString()))
            .andExpect(jsonPath("$.items[0].counts.SUBMITTED").value(2))
            .andExpect(jsonPath("$.items[0].counts.INTERVIEW").value(1))
            .andExpect(jsonPath("$.items[0].counts.SCREENING").value(0))
            .andExpect(jsonPath("$.items[0].counts.OFFER").value(0))
            .andExpect(jsonPath("$.items[0].counts.HIRED").value(0))
            .andExpect(jsonPath("$.items[0].counts.REJECTED").value(0));
    }

    @Test
    void excludesWithdrawn() throws Exception {
        saveApplication(job, ApplicationStatus.WITHDRAWN);
        saveApplication(job, ApplicationStatus.SUBMITTED);

        stats(job.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].counts.SUBMITTED").value(1))
            .andExpect(jsonPath("$.items[0].counts.WITHDRAWN").doesNotExist())
            .andExpect(jsonPath("$.items[0].totalApplications").value(2));
    }

    @Test
    void totalCountsReapplicationsRatherThanDistinctCandidates() throws Exception {
        saveApplication(job, ApplicationStatus.SUBMITTED);
        saveApplication(job, ApplicationStatus.WITHDRAWN);
        saveApplication(job, ApplicationStatus.REJECTED);
        jdbc.update("update recruitment.applications set user_id=? where job_id=?", UUID.randomUUID(), job);
        stats(job.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].totalApplications").value(3))
            .andExpect(jsonPath("$.items[0].counts.SUBMITTED").value(1))
            .andExpect(jsonPath("$.items[0].counts.REJECTED").value(1))
            .andExpect(jsonPath("$.items[0].counts.WITHDRAWN").doesNotExist());
    }

    @Test
    void unknownJobIdGivesZeroRow() throws Exception {
        UUID empty = UUID.randomUUID();

        stats(empty.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].jobId").value(empty.toString()))
            .andExpect(jsonPath("$.items[0].counts.SUBMITTED").value(0))
            .andExpect(jsonPath("$.items[0].totalApplications").value(0))
            .andExpect(jsonPath("$.items[0].invitedCount").value(0))
            .andExpect(jsonPath("$.items[0].appliedFromInviteCount").value(0));
    }

    @Test
    void countsInvitationsAndApplied() throws Exception {
        saveInvitation(job, InvitationStatus.SENT);
        saveInvitation(job, InvitationStatus.DECLINED);
        saveInvitation(job, InvitationStatus.APPLIED);

        stats(job.toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].invitedCount").value(3))
            .andExpect(jsonPath("$.items[0].appliedFromInviteCount").value(1));
    }

    @Test
    void returnsOneRowPerRequestedJob() throws Exception {
        UUID second = UUID.randomUUID();
        saveApplication(job, ApplicationStatus.SUBMITTED);
        saveApplication(second, ApplicationStatus.HIRED);

        stats(job + "," + second).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[?(@.jobId=='" + second + "')].counts.HIRED").value(1));
    }

    @Test
    void emptyJobIdsGivesEmptyList() throws Exception {
        mvc.perform(get(PATH).header("Authorization", hr()).header("X-Internal-Key", KEY))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void wrongOrMissingKeyIs401() throws Exception {
        mvc.perform(get(PATH + "?jobIds=" + job).header("Authorization", hr())
            .header("X-Internal-Key", "wrong")).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH + "?jobIds=" + job).header("Authorization", hr()))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void candidateTokenIs403() throws Exception {
        mvc.perform(get(PATH + "?jobIds=" + job).header("Authorization", candidate())
            .header("X-Internal-Key", KEY)).andExpect(status().isForbidden());
    }
}
