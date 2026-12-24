package com.rikkei.jobs.recruitment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * NT-08: tái hiện lỗi đã ghi trong docs/bugs.md. Tag {@code nt08-bug} không nằm trong bộ {@code nt08} nên CI vẫn
 * xanh; chạy riêng bằng {@code mvn test -Dgroups=nt08-bug}. Sửa xong lỗi nào thì chuyển test đó sang bộ chính.
 */
@Tag("nt08-bug")
class Nt08RecruitmentKnownBugsTest extends ApplicationIntegrationSupport {

    /**
     * BUG-02: ứng viên khác mở đơn, tải CV hay rút đơn của người khác nhận 403, tức là xác nhận id đó tồn tại.
     * Quy ước NT-08 là dữ liệu người khác trả 404 (như HR công ty khác đang nhận).
     */
    @Test
    void bug02OtherCandidateGets404OnSomeoneElsesApplication() throws Exception {
        UUID id = apply();
        String other = token(UUID.randomUUID(), Role.CANDIDATE, null);
        mvc.perform(get("/recruitment/me/applications/" + id).header("Authorization", other))
            .andExpect(status().isNotFound());
        mvc.perform(get("/recruitment/applications/" + id + "/cv").header("Authorization", other))
            .andExpect(status().isNotFound());
        mvc.perform(post("/recruitment/me/applications/" + id + "/withdraw").header("Authorization", other)
                .contentType("application/json").content("{\"reason\":\"Rút hộ người khác\"}"))
            .andExpect(status().isNotFound());
    }

    /** BUG-03 (phạm vi recruitment): page rất lớn làm offset vượt Integer.MAX_VALUE, API trả 500 thay vì 400. */
    @Test
    void bug03HugePageGets400() throws Exception {
        String hr = token(UUID.randomUUID(), Role.HR, company);
        mvc.perform(get("/recruitment/hr/applications?page=999999999&size=100").header("Authorization", hr))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/recruitment/me/applications?page=999999999&size=100").header("Authorization", candidate()))
            .andExpect(status().isBadRequest());
    }

    /** BUG-01 (phạm vi recruitment): sai vai trò mà body sai nhận 400 thay vì 403. */
    @Test
    void bug01WrongRoleWithInvalidBodyGets403() throws Exception {
        mvc.perform(post("/recruitment/jobs/" + job + "/apply").header("Authorization", token(UUID.randomUUID(), Role.HR, company))
                .contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
    }
}
