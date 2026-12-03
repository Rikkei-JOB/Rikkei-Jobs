package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.client.ApplicationStatsClient;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: bảng JD của HR kèm số đơn theo trạng thái và số lời mời đã gửi. */
class JobApplicationStatsApiTest extends CompanyApiTestSupport {

    private static final String PATH = "/companies/me/jobs/application-stats";

    private ResultActions stats(UUID hrUser) throws Exception {
        return mvc.perform(get(PATH).header("Authorization", "Bearer " + token(hrUser, Role.HR)));
    }

    private void recruitmentSays(Map<UUID, ApplicationStatsClient.JobStats> byJob) {
        when(applicationStats.statsFor(any(), anyString())).thenReturn(byJob);
    }

    private ApplicationStatsClient.JobStats counts(long submitted, long interview, long invited,
        long appliedFromInvite) {
        return new ApplicationStatsClient.JobStats(
            Map.of("SUBMITTED", submitted, "SCREENING", 0L, "INTERVIEW", interview,
                "OFFER", 0L, "HIRED", 0L, "REJECTED", 0L),
            invited, appliedFromInvite, submitted + interview + 1);
    }

    @Test
    void returnsCountsForEveryJobOfCompany() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job first = saveJob(company.getId(), JobStatus.APPROVED);
        Job second = saveJob(company.getId(), JobStatus.DRAFT);
        recruitmentSays(Map.of(first.getId(), counts(2, 1, 0, 0)));

        stats(HR1).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[?(@.jobId=='" + first.getId() + "')].counts.SUBMITTED").value(2))
            .andExpect(jsonPath("$.items[?(@.jobId=='" + first.getId() + "')].counts.INTERVIEW").value(1))
            .andExpect(jsonPath("$.items[?(@.jobId=='" + second.getId() + "')].counts.SUBMITTED").value(0));
    }

    @Test
    void carriesJobFieldsForTheTable() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        recruitmentSays(Map.of(job.getId(), counts(1, 0, 0, 0)));

        stats(HR1).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].title").value("JD mẫu"))
            .andExpect(jsonPath("$.items[0].status").value("APPROVED"))
            .andExpect(jsonPath("$.items[0].totalApplications").value(2));
    }

    @Test
    void carriesInviteCounters() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        recruitmentSays(Map.of(job.getId(), counts(0, 0, 18, 3)));

        stats(HR1).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].invitedCount").value(18))
            .andExpect(jsonPath("$.items[0].appliedFromInviteCount").value(3));
    }

    @Test
    void onlyOwnCompanyJobs() throws Exception {
        Company a = saveCompany("1000000001", CompanyStatus.ACTIVE);
        Company b = saveCompany("1000000002", CompanyStatus.ACTIVE);
        linkHr(HR1, a.getId());
        linkHr(HR2, b.getId());
        saveJob(a.getId(), JobStatus.APPROVED);
        Job jobOfB = saveJob(b.getId(), JobStatus.APPROVED);
        recruitmentSays(Map.of());

        stats(HR1).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[?(@.jobId=='" + jobOfB.getId() + "')]").isEmpty());
    }

    @Test
    void asksRecruitmentOnlyForOwnJobs() throws Exception {
        Company a = saveCompany("1000000001", CompanyStatus.ACTIVE);
        Company b = saveCompany("1000000002", CompanyStatus.ACTIVE);
        linkHr(HR1, a.getId());
        Job mine = saveJob(a.getId(), JobStatus.APPROVED);
        saveJob(b.getId(), JobStatus.APPROVED);
        recruitmentSays(Map.of());

        stats(HR1).andExpect(status().isOk());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UUID>> asked = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(applicationStats).statsFor(asked.capture(), anyString());
        assertThat(asked.getValue()).containsExactly(mine.getId());
    }

    @Test
    void companyWithoutJobsSkipsRecruitment() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());

        stats(HR1).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        org.mockito.Mockito.verify(applicationStats, org.mockito.Mockito.never())
            .statsFor(any(), anyString());
    }

    @Test
    void hrWithoutCompanyIs404() throws Exception {
        stats(UUID.randomUUID()).andExpect(status().isNotFound());
    }

    /**
     * DN-07 đổi quy tắc toàn hệ thống: HR của công ty bị khoá nhận 401 ACCOUNT_DISABLED ở MỌI endpoint,
     * do HrLockedFilter chặn trước khi vào controller. Nhánh 403 COMPANY_LOCKED trong service vẫn giữ
     * làm lớp phòng thủ thứ hai, nhưng qua HTTP thì không ai chạm tới nó nữa.
     */
    @Test
    void lockedCompanyIs401() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.LOCKED);
        linkHr(HR1, company.getId());
        saveJob(company.getId(), JobStatus.APPROVED);

        stats(HR1).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void recruitmentDownIs503() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        saveJob(company.getId(), JobStatus.APPROVED);
        when(applicationStats.statsFor(any(), anyString()))
            .thenThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE));

        stats(HR1).andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void candidateTokenIs403() throws Exception {
        mvc.perform(get(PATH).header("Authorization",
                "Bearer " + token(UUID.randomUUID(), Role.CANDIDATE)))
            .andExpect(status().isForbidden());
    }

    /** Endpoint cũ của DN-02/DN-05 đếm JD theo trạng thái JD — khác hẳn, và phải giữ nguyên. */
    @Test
    void summaryEndpointUnchanged() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        saveJob(company.getId(), JobStatus.DRAFT);

        mvc.perform(get("/companies/me/jobs/summary")
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.byStatus.DRAFT").value(1))
            .andExpect(jsonPath("$.expiringSoon").exists());
    }
}
