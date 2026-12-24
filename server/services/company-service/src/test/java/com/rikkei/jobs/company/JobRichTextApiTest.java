package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.util.RichTextRules;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm tra lọc HTML và giới hạn độ dài văn bản thuần cho mô tả/yêu cầu/quyền lợi của JD (UI-02 M6). */
class JobRichTextApiTest extends CompanyApiTestSupport {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");

    private Company company;

    @BeforeEach
    void setUp() {
        company = saveCompany("1111111111", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        when(skillCatalog.skillIds(any())).thenReturn(Set.of(JAVA));
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    private String hr1() {
        return "Bearer " + token(HR1, Role.HR);
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    /** Dữ liệu JD đầy đủ để gửi duyệt, truyền description tuỳ biến. */
    private static Map<String, Object> submittableBody(String description) {
        return body(
                "title", "Lập trình viên Java",
                "position", "Backend Developer",
                "level", "JUNIOR",
                "type", "FULLTIME",
                "quantity", 2,
                "provinceCodes", List.of("HA_NOI"),
                "workMode", "ONSITE",
                "salaryMin", 10_000_000L,
                "salaryMax", 20_000_000L,
                "description", description,
                "deadline", today().plusDays(10).toString(),
                "skills", List.of(body("skillId", JAVA.toString(), "required", true, "minScore", 60)));
    }

    private ResultActions postJob(Object payload) throws Exception {
        return mvc.perform(post("/jobs")
                .header("Authorization", hr1())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    private ResultActions putJob(UUID id, Object payload) throws Exception {
        return mvc.perform(put("/jobs/" + id)
                .header("Authorization", hr1())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    private ResultActions submitJob(UUID id) throws Exception {
        return mvc.perform(post("/jobs/" + id + "/submit")
                .header("Authorization", hr1()));
    }

    @Test
    void createStripsScriptTagFromRichTextFields() throws Exception {
        String id = JSON.readTree(postJob(body(
                        "title", "Backend Java",
                        "description", "<p>ok</p><script>x</script>",
                        "requirements", "<ul><li>Java</li></ul><script>y</script>",
                        "benefits", "<p>Thưởng</p><script>z</script>"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", containsString("<p>ok</p>")))
                .andExpect(jsonPath("$.requirements", not(containsString("script"))))
                .andExpect(jsonPath("$.benefits", not(containsString("script"))))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        Job saved = jobs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getDescription()).doesNotContain("script").contains("<p>ok</p>");
        assertThat(saved.getRequirements()).doesNotContain("script").contains("<li>Java</li>");
        assertThat(saved.getBenefits()).doesNotContain("script").contains("<p>Thưởng</p>");
    }

    @Test
    void createRemovesOnclickAndJavascriptProtocol() throws Exception {
        String id = JSON.readTree(postJob(body(
                        "title", "Backend Java",
                        "description", "<p onclick=\"alert(1)\">ok</p><a href=\"javascript:alert(1)\">bấm</a>"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description", not(containsString("onclick"))))
                .andExpect(jsonPath("$.description", not(containsString("javascript:"))))
                .andExpect(jsonPath("$.description", containsString("ok")))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        Job saved = jobs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getDescription()).doesNotContain("onclick").doesNotContain("javascript:");
    }

    @Test
    void createKeepsHttpsLinkAndAddsRelAttribute() throws Exception {
        String id = JSON.readTree(postJob(body(
                        "title", "Backend Java",
                        "description", "<p><a href=\"https://a.vn\">Trang chủ</a></p>"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description", containsString("href=\"https://a.vn\"")))
                .andExpect(jsonPath("$.description", containsString("rel=\"noopener noreferrer\"")))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        Job saved = jobs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getDescription())
                .contains("href=\"https://a.vn\"")
                .contains("rel=\"noopener noreferrer\"");
    }

    @Test
    void createPreservesPlainTextWithoutEscaping() throws Exception {
        String plain = "Dòng 1\nDòng 2";
        String id = JSON.readTree(postJob(body(
                        "title", "Backend Java",
                        "description", plain,
                        "requirements", "Kinh nghiệm < 2 năm & SQL"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(plain))
                .andExpect(jsonPath("$.requirements").value("Kinh nghiệm < 2 năm & SQL"))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        Job saved = jobs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getDescription()).isEqualTo(plain);
        assertThat(saved.getRequirements()).isEqualTo("Kinh nghiệm < 2 năm & SQL");
    }

    @Test
    void updateSanitizesHtmlAndStoresNullWhenPlainTextEmpty() throws Exception {
        Job job = saveJob(company.getId(), JobStatus.DRAFT);

        putJob(job.getId(), body(
                "title", "Backend Java",
                "description", "<p onclick=\"evil()\">Đã sửa</p><script>x</script>",
                "requirements", "<p>&nbsp;</p>",
                "benefits", "<p><br></p>"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description", not(containsString("script"))))
                .andExpect(jsonPath("$.description", not(containsString("onclick"))))
                .andExpect(jsonPath("$.description", containsString("Đã sửa")))
                .andExpect(jsonPath("$.requirements").value(nullValue()))
                .andExpect(jsonPath("$.benefits").value(nullValue()));

        Job saved = jobs.findById(job.getId()).orElseThrow();
        assertThat(saved.getDescription()).doesNotContain("script").doesNotContain("onclick").contains("Đã sửa");
        assertThat(saved.getRequirements()).isNull();
        assertThat(saved.getBenefits()).isNull();
    }

    @Test
    void descriptionOver5000PlainCharsRejectedWith400() throws Exception {
        postJob(body("title", "Backend Java", "description", "<p>" + "a".repeat(5001) + "</p>"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 5000 ký tự"));

        postJob(body("title", "Backend Java", "requirements", "b".repeat(3001)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.requirements").value("Tối đa 3000 ký tự"));

        postJob(body("title", "Backend Java", "benefits", "c".repeat(3001)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.benefits").value("Tối đa 3000 ký tự"));

        assertThat(jobs.count()).isZero();
    }

    @Test
    void fourThousandPlainCharsAcrossManyStrongTagsPasses() throws Exception {
        String html = "<p>" + "<strong>abcd</strong>".repeat(1000) + "</p>";
        assertThat(html.length()).isGreaterThan(5000);

        postJob(body("title", "Backend Java", "description", html))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description", containsString("<strong>abcd</strong>")));
    }

    @Test
    void rawHtmlOver50000CharsRejectedBeforeSanitizing() throws Exception {
        String raw = "<p>ok</p><!-- " + "x".repeat(RichTextRules.MAX_RAW_LENGTH) + " -->";
        assertThat(raw.length()).isGreaterThan(RichTextRules.MAX_RAW_LENGTH);

        postJob(body("title", "Backend Java", "description", raw))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Tối đa 5000 ký tự"));

        assertThat(jobs.count()).isZero();
    }

    @Test
    void submitWithNbspOnlyDescriptionRejectedWith400() throws Exception {
        String id = JSON.readTree(postJob(submittableBody("<p>&nbsp;</p>"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        UUID jobId = UUID.fromString(id);

        submitJob(jobId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Không được để trống"));

        // JD cũ hoặc dữ liệu ghi sẵn có <p>&nbsp;</p> trong DB cũng bị chặn khi gửi duyệt.
        Job stored = jobs.findById(jobId).orElseThrow();
        stored.setDescription("<p>&nbsp;</p>");
        jobs.saveAndFlush(stored);

        submitJob(jobId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").value("Không được để trống"));
    }

    @Test
    void submitWithValidHtmlDescriptionPasses() throws Exception {
        String id = JSON.readTree(postJob(submittableBody("<p>Mô tả</p>"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        submitJob(UUID.fromString(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.description").value("<p>Mô tả</p>"));
    }
}
