package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.util.CloudinarySigner;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/** Kiểm thử API ký upload ảnh giới thiệu {@code POST /companies/images/sign} (DN-01/DN-02). */
@TestPropertySource(properties = {
    "app.cloudinary.cloud-name=demo",
    "app.cloudinary.api-key=123456",
    "app.cloudinary.api-secret=test-secret"
})
class CompanyImageSignApiTest extends CompanyApiTestSupport {

    private static final String SIGN_PATH = "/companies/images/sign";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void hrCoCongTy_nhanChuKy() throws Exception {
        Company c = saveCompany("0100000001", CompanyStatus.ACTIVE);
        linkHr(HR1, c.getId());

        String body = mvc.perform(post(SIGN_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cloudName").value("demo"))
                .andExpect(jsonPath("$.apiKey").value("123456"))
                .andExpect(jsonPath("$.folder").value("rikkei-jobs/intro"))
                .andExpect(jsonPath("$.allowedFormats").value("jpg,png"))
                .andExpect(jsonPath("$.apiSecret").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).doesNotContain("test-secret");

        JsonNode root = JSON.readTree(body);
        long ts = root.get("timestamp").asLong();
        String expectedSignature = CloudinarySigner.sign(
                Map.of(
                        "allowed_formats", "jpg,png",
                        "folder", "rikkei-jobs/intro",
                        "timestamp", String.valueOf(ts)),
                "test-secret");
        assertThat(root.get("signature").asText()).isEqualTo(expectedSignature);
    }

    @Test
    void ungVien_bi403() throws Exception {
        mvc.perform(post(SIGN_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR1, Role.CANDIDATE)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void khongToken_bi401() throws Exception {
        mvc.perform(post(SIGN_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void hrChuaGanCongTy_bi404() throws Exception {
        mvc.perform(post(SIGN_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR2, Role.HR)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void congTyBiKhoa_bi401() throws Exception {
        Company locked = saveCompany("0100000002", CompanyStatus.LOCKED);
        linkHr(HR1, locked.getId());

        mvc.perform(post(SIGN_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }
}
