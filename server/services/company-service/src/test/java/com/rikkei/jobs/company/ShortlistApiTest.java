package com.rikkei.jobs.company;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: danh sách quan tâm theo JD, dùng chung trong công ty. */
class ShortlistApiTest extends CompanyApiTestSupport {

    /** GET danh sách quan tâm trả thẻ ứng viên đầy đủ, nên phải có dữ liệu hồ sơ công khai tương ứng. */
    private void profileKnows(UUID candidateId) {
        org.mockito.Mockito.when(publicCandidates.search(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
            .thenReturn(new PublicCandidateClient.Result(List.of(new PublicCandidateClient.Candidate(
                candidateId, "Ứng viên", null, null, "IOC", "K62-CNTT", Map.<UUID, BigDecimal>of())), false));
    }

    private String hr(UUID userId) {
        return "Bearer " + token(userId, Role.HR);
    }

    private ResultActions add(UUID jobId, UUID candidate, UUID hrUser) throws Exception {
        return mvc.perform(post("/jobs/" + jobId + "/shortlist/" + candidate)
            .header("Authorization", hr(hrUser)));
    }

    private ResultActions list(UUID jobId, UUID hrUser) throws Exception {
        return mvc.perform(get("/jobs/" + jobId + "/shortlist").header("Authorization", hr(hrUser)));
    }

    private ResultActions remove(UUID jobId, UUID candidate, UUID hrUser) throws Exception {
        return mvc.perform(delete("/jobs/" + jobId + "/shortlist/" + candidate)
            .header("Authorization", hr(hrUser)));
    }

    @Test
    void addsAndListsShortlist() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID candidate = UUID.randomUUID();
        profileKnows(candidate);

        add(job.getId(), candidate, HR1).andExpect(status().isCreated())
            .andExpect(jsonPath("$.shortlisted").value(true));
        org.mockito.Mockito.when(invitations.invitability(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
            .thenReturn(new com.rikkei.jobs.company.client.InvitationClient.InvitabilityResult(Map.of(candidate,
                new com.rikkei.jobs.company.client.InvitationClient.Invitability(false,"ALREADY_APPLIED",true)), false));
        list(job.getId(), HR1).andExpect(status().isOk());
        list(job.getId(), HR1).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].email").doesNotExist())
            .andExpect(jsonPath("$.items[0].phone").doesNotExist())
            .andExpect(jsonPath("$.items[0].applied").value(true))
            .andExpect(jsonPath("$.items[0].userId").value(candidate.toString()));
        var cached = jdbc.queryForList("select * from company.candidate_index where user_id=?", candidate);
        org.assertj.core.api.Assertions.assertThat(cached).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(cached.toString()).doesNotContain("email", "phone", "@example.test");
    }

    @Test
    void duplicateIs409() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID candidate = UUID.randomUUID();
        add(job.getId(), candidate, HR1).andExpect(status().isCreated());

        add(job.getId(), candidate, HR1).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SHORTLIST_DUPLICATE"));
    }

    @Test
    void removeIs204AndGone() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID candidate = UUID.randomUUID();
        add(job.getId(), candidate, HR1).andExpect(status().isCreated());

        remove(job.getId(), candidate, HR1).andExpect(status().isNoContent());

        list(job.getId(), HR1).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void removeUnknownIs204() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);

        remove(job.getId(), UUID.randomUUID(), HR1).andExpect(status().isNoContent());
    }

    /** Một công ty thường có nhiều HR cùng tuyển một vị trí. */
    @Test
    void sharedAcrossHrOfSameCompany() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        linkHr(HR2, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID candidate = UUID.randomUUID();
        profileKnows(candidate);

        add(job.getId(), candidate, HR1).andExpect(status().isCreated());

        list(job.getId(), HR2).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(candidate.toString()));
    }

    @Test
    void otherCompanyJobIs404() throws Exception {
        Company a = saveCompany("1000000001", CompanyStatus.ACTIVE);
        Company b = saveCompany("1000000002", CompanyStatus.ACTIVE);
        linkHr(HR1, a.getId());
        linkHr(HR2, b.getId());
        Job jobOfA = saveJob(a.getId(), JobStatus.APPROVED);
        UUID candidate = UUID.randomUUID();

        add(jobOfA.getId(), candidate, HR2).andExpect(status().isNotFound());
        list(jobOfA.getId(), HR2).andExpect(status().isNotFound());
        remove(jobOfA.getId(), candidate, HR2).andExpect(status().isNotFound());
    }

    @Test
    void unknownJobIs404() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());

        list(UUID.randomUUID(), HR1).andExpect(status().isNotFound());
    }

    /**
     * DN-07 đổi quy tắc toàn hệ thống: HR của công ty bị khoá nhận 401 ACCOUNT_DISABLED ở MỌI endpoint,
     * do HrLockedFilter chặn trước khi vào controller. Nhánh 403 COMPANY_LOCKED trong service vẫn giữ
     * làm lớp phòng thủ thứ hai, nhưng qua HTTP thì không ai chạm tới nó nữa.
     */
    @Test
    void lockedCompanyIs401Everywhere() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.LOCKED);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID candidate = UUID.randomUUID();

        add(job.getId(), candidate, HR1).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        remove(job.getId(), candidate, HR1).andExpect(status().isUnauthorized());
        list(job.getId(), HR1).andExpect(status().isUnauthorized());
    }

    @Test
    void candidateTokenIs403() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);

        mvc.perform(get("/jobs/" + job.getId() + "/shortlist")
                .header("Authorization", "Bearer " + token(UUID.randomUUID(), Role.CANDIDATE)))
            .andExpect(status().isForbidden());
    }

    @Test
    void shortlistWorksForDraftJobToo() throws Exception {
        Company company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job draft = saveJob(company.getId(), JobStatus.DRAFT);

        add(draft.getId(), UUID.randomUUID(), HR1).andExpect(status().isCreated());
    }
}
