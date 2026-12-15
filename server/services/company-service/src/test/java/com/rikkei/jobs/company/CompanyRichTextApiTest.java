package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.util.RichTextRules;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm tra lọc HTML và giới hạn 3000 ký tự văn bản thuần cho mô tả công ty (UI-02 M6). */
class CompanyRichTextApiTest extends CompanyApiTestSupport {

    private static final ObjectMapper JSON = new ObjectMapper();

    private Company company;

    @BeforeEach
    void setUp() {
        company = saveCompany("1111111111", CompanyStatus.ACTIVE);
        company.setDescription("Mô tả ban đầu");
        company = companies.save(company);
        linkHr(HR1, company.getId());
    }

    private String staffAuth() {
        return "Bearer " + token(Role.STAFF);
    }

    private String hrAuth() {
        return "Bearer " + token(HR1, Role.HR);
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private ResultActions staffCreate(String taxCode, String description) throws Exception {
        return mvc.perform(post("/staff/companies")
                .header("Authorization", staffAuth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body(
                        "name", "Công ty Rikkei",
                        "taxCode", taxCode,
                        "description", description))));
    }

    private ResultActions hrPutMe(String description) throws Exception {
        return mvc.perform(put("/companies/me")
                .header("Authorization", hrAuth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body(
                        "name", "Công ty Rikkei",
                        "description", description))));
    }

    private ResultActions hrPutById(UUID id, String description) throws Exception {
        return mvc.perform(put("/companies/" + id)
                .header("Authorization", hrAuth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body(
                        "name", "Công ty Rikkei",
                        "description", description))));
    }

    @Test
    void staffCreateStripsMaliciousHtmlAndKeepsSafeTags() throws Exception {
        String dirty = "<p onclick=\"evil()\">Giới thiệu <strong>Rikkei</strong></p>"
                + "<script>alert(1)</script>"
                + "<a href=\"javascript:alert(1)\">xấu</a>"
                + "<a href=\"https://rikkei.vn\" target=\"_blank\">Trang chủ</a>";

        String id = JSON.readTree(staffCreate("0101234567", dirty)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))))
                .andExpect(jsonPath("$.description", not(containsString("javascript:"))))
                .andExpect(jsonPath("$.description", not(containsString("target"))))
                .andExpect(jsonPath("$.description", containsString("<strong>Rikkei</strong>")))
                .andExpect(jsonPath("$.description", containsString("href=\"https://rikkei.vn\"")))
                .andExpect(jsonPath("$.description", containsString("rel=\"noopener noreferrer\"")))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        Company saved = companies.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getDescription())
                .doesNotContain("script")
                .doesNotContain("onclick")
                .doesNotContain("javascript:")
                .contains("<strong>Rikkei</strong>")
                .contains("rel=\"noopener noreferrer\"");
    }

    @Test
    void hrUpdateSanitizesMaliciousHtmlViaMeAndById() throws Exception {
        hrPutMe("<p onclick=\"alert(1)\">Mô tả <em>mới</em></p><script>x</script><img src=x onerror=alert(1)>")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))))
                .andExpect(jsonPath("$.description", not(containsString("img"))))
                .andExpect(jsonPath("$.description", not(containsString("onerror"))))
                .andExpect(jsonPath("$.description", containsString("<em>mới</em>")));

        assertThat(companies.findById(company.getId()).orElseThrow().getDescription())
                .doesNotContain("script")
                .doesNotContain("onclick")
                .contains("<em>mới</em>");

        hrPutById(company.getId(), "<ul><li>Chế độ tốt</li></ul><iframe src=\"https://evil.test\">x</iframe>")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", not(containsString("iframe"))))
                .andExpect(jsonPath("$.description", containsString("<ul><li>Chế độ tốt</li></ul>")));
    }

    @Test
    void emptyPlainTextAfterSanitizingBecomesNull() throws Exception {
        String id = JSON.readTree(staffCreate("0101234568", "<p>&nbsp;</p>")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        assertThat(companies.findById(UUID.fromString(id)).orElseThrow().getDescription()).isNull();

        hrPutMe("<p><br></p>")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(nullValue()));
        assertThat(companies.findById(company.getId()).orElseThrow().getDescription()).isNull();

        hrPutMe("<script>alert(1)</script>")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(nullValue()));
        assertThat(companies.findById(company.getId()).orElseThrow().getDescription()).isNull();
    }

    @Test
    void plainTextPreservedVerbatimOnCreateUpdateAndRead() throws Exception {
        String plain = "Dòng 1\nQuy mô < 500 nhân sự & phát triển AI";
        String id = JSON.readTree(staffCreate("0101234569", plain)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(plain))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        UUID createdId = UUID.fromString(id);
        assertThat(companies.findById(createdId).orElseThrow().getDescription()).isEqualTo(plain);

        mvc.perform(get("/public/companies/" + createdId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(plain));
        mvc.perform(get("/staff/companies/" + createdId).header("Authorization", staffAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(plain));

        String updatedPlain = "Giới thiệu thuần\nTăng trưởng > 30% & mở rộng";
        hrPutMe(updatedPlain)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(updatedPlain));
        assertThat(companies.findById(company.getId()).orElseThrow().getDescription()).isEqualTo(updatedPlain);
    }

    @Test
    void descriptionOver3000PlainCharsRejectedWith400() throws Exception {
        long initialCount = companies.count();

        staffCreate("0101234570", "<p>" + "a".repeat(3001) + "</p>")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 3000 ký tự"));

        staffCreate("0101234570", "a".repeat(3001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 3000 ký tự"));

        assertThat(companies.count()).isEqualTo(initialCount);

        hrPutMe("<p>" + "b".repeat(3001) + "</p>")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 3000 ký tự"));

        assertThat(companies.findById(company.getId()).orElseThrow().getDescription()).isEqualTo("Mô tả ban đầu");

        hrPutMe("<p>" + "b".repeat(3000) + "</p>")
                .andExpect(status().isOk());
    }

    @Test
    void rawHtmlOverMaxRawLengthRejectedWith400() throws Exception {
        String raw = "<p>ok</p><!-- " + "x".repeat(RichTextRules.MAX_RAW_LENGTH) + " -->";
        assertThat(raw.length()).isGreaterThan(RichTextRules.MAX_RAW_LENGTH);

        staffCreate("0101234571", raw)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 3000 ký tự"));

        hrPutMe(raw)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 3000 ký tự"));
    }

    @Test
    void twentyFiveHundredPlainCharsInManyTagsPasses() throws Exception {
        String html = "<p>" + "<strong>abcde</strong>".repeat(500) + "</p>";
        assertThat(RichTextRules.plainTextLength(html)).isEqualTo(2500);
        assertThat(html.length()).isGreaterThan(3000);

        staffCreate("0101234572", html)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description", containsString("<strong>abcde</strong>")));

        hrPutMe(html)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<strong>abcde</strong>")));
    }

    @Test
    void readEndpointsReturnSanitizedDescription() throws Exception {
        String dirtyCreate = "<p onclick=\"x()\">Giới thiệu <strong>Rikkei</strong></p><script>evil()</script>";
        String id = JSON.readTree(staffCreate("0101234573", dirtyCreate)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        UUID createdId = UUID.fromString(id);
        linkHr(HR2, createdId);
        String hr2Auth = "Bearer " + token(HR2, Role.HR);

        mvc.perform(get("/companies/me").header("Authorization", hr2Auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<strong>Rikkei</strong>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));

        mvc.perform(get("/public/companies/" + createdId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<strong>Rikkei</strong>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));

        mvc.perform(get("/staff/companies/" + createdId).header("Authorization", staffAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<strong>Rikkei</strong>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));

        mvc.perform(get("/companies/" + createdId).header("Authorization", staffAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<strong>Rikkei</strong>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));

        // HR sửa mô tả, cả ba nhóm endpoint đọc đều trả kết quả đã lọc mới.
        hrPutMe("<p onclick=\"y()\">Cập nhật <em>hồ sơ</em></p><script>bad()</script>")
                .andExpect(status().isOk());

        mvc.perform(get("/companies/me").header("Authorization", hrAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<em>hồ sơ</em>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));

        mvc.perform(get("/public/companies/" + company.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<em>hồ sơ</em>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));

        mvc.perform(get("/staff/companies/" + company.getId()).header("Authorization", staffAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", containsString("<em>hồ sơ</em>")))
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))));
    }
}
