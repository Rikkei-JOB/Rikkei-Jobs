package com.rikkei.jobs.company.nt08;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * NT-08: tái hiện lỗi đã ghi trong docs/bugs.md. Tag {@code nt08-bug} không nằm trong bộ {@code nt08} nên CI vẫn
 * xanh; chạy riêng bằng {@code mvn test -Dgroups=nt08-bug}. NT-11 sửa xong lỗi nào thì chuyển test đó sang bộ chính.
 */
@Tag("nt08-bug")
class Nt08CompanyKnownBugsTest extends CompanyApiTestSupport {

    /** BUG-01: kiểm body (@Valid) chạy trước @PreAuthorize, nên sai vai trò mà body sai nhận 400 thay vì 403. */
    @Test
    void bug01WrongRoleWithInvalidBodyGets403() throws Exception {
        mvc.perform(post("/jobs").header("Authorization", "Bearer " + token(UUID.randomUUID(), Role.CANDIDATE))
                .contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
    }

    /** BUG-03: page rất lớn làm offset vượt Integer.MAX_VALUE, Hibernate ném lỗi và API trả 500 thay vì 400. */
    @Test
    void bug03HugePageGets400() throws Exception {
        String staff = "Bearer " + token(UUID.randomUUID(), Role.STAFF);
        for (String url : new String[] {"/staff/jobs?page=999999999&size=100", "/staff/companies?page=999999999&size=100"}) {
            mvc.perform(get(url).header("Authorization", staff)).andExpect(status().isBadRequest());
        }
    }

    /**
     * BUG-11: recruitment chậm hoặc tạm ngừng thì cả màn tìm ứng viên (và danh sách quan tâm, xuất Excel) trả 503 với
     * câu "Không gửi được lời mời", dù HR chỉ đang tìm. Quyền mời chỉ dùng cho nút "Mời", không nên kéo sập cả danh sách.
     */
    @Test
    void bug11SearchSurvivesRecruitmentOutage() throws Exception {
        UUID java = UUID.fromString("00000000-0000-0000-0008-000000000001");
        Company company = saveCompany("0800000011", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        JobSkill skill = new JobSkill();
        skill.setJobId(job.getId());
        skill.setSkillId(java);
        skill.setRequired(true);
        skill.setMinScore(50);
        jobSkills.save(skill);
        when(skillCatalog.skills(anyString())).thenReturn(List.of(new CatalogSkill(java, "JAVA", "Java")));
        when(publicCandidates.search(any(), any(), anyString())).thenReturn(new PublicCandidateClient.Result(List.of(
            new PublicCandidateClient.Candidate(UUID.randomUUID(), "Nguyễn Văn An", null, "Java", "IOC", "K62",
                Map.of(java, BigDecimal.valueOf(80)))), false));
        when(invitations.invitability(any(), anyString())).thenThrow(new CompanyException(
            CompanyErrorCode.EXTERNAL_UNAVAILABLE, "Không gửi được lời mời, vui lòng thử lại."));

        mvc.perform(get("/jobs/" + job.getId() + "/candidates")
                .header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk());
    }
}
