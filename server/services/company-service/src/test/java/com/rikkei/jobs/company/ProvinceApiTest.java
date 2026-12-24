package com.rikkei.jobs.company;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import org.junit.jupiter.api.Test;

class ProvinceApiTest extends CompanyApiTestSupport {

    private static final String URL = "/companies/provinces";

    @Test
    void hrCanListProvinces() throws Exception {
        mvc.perform(get(URL).header("Authorization", "Bearer " + token(Role.HR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(34))
            .andExpect(jsonPath("$[0].code").value("HA_NOI"))
            .andExpect(jsonPath("$[0].name").value("Hà Nội"));
    }

    @Test
    void candidateCanListProvinces() throws Exception {
        mvc.perform(get(URL).header("Authorization", "Bearer " + token(Role.CANDIDATE)))
            .andExpect(status().isOk());
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }
}
