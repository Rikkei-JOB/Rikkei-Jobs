package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.client.ChangeLogClient;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.entity.SelfAssessment;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** NT-12: ADMIN quản lý mẫu phiếu của DG-01 (nhật ký sang profile-service được mock). */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment_admin_templates;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class AdminTemplateApiTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    com.rikkei.jobs.assessment.service.InternshipEvaluationAccess internshipAccess;

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;
    @Autowired EvaluationTemplateRepository templates;
    @Autowired SelfAssessmentRepository selfAssessments;
    @MockBean ChangeLogClient changeLog;

    @BeforeEach
    void resetMock() {
        reset(changeLog);
    }

    @Test
    void createListUpdateAndDeleteUnusedTemplate() throws Exception {
        JsonNode created = body(call(post("/admin/evaluation-templates"), Role.ADMIN,
                template("NT12 Giữa kỳ", "INTERNSHIP", criterion("JAVA", "Viết Java đúng", 2), criterion("sql", "Truy vấn", 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inUse").value(false))
                .andExpect(jsonPath("$.criteria[1].skillCode").value("SQL"))
                .andExpect(jsonPath("$.criteria[1].sortOrder").value(2)));
        String id = created.path("id").asText();
        verify(changeLog).record(eq(id), eq("Thêm mẫu"), anyList(), anyString());

        call(post("/admin/evaluation-templates"), Role.ADMIN,
                template("nt12 giữa KỲ", "INTERNSHIP", criterion("GIT", "Git", 1))).andExpect(status().isConflict());

        // Mẫu chưa có phiếu: thay toàn bộ tiêu chí được.
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("NT12 Giữa kỳ", "INTERVIEW", criterion("OOP", "Hướng đối tượng", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.context").value("INTERVIEW"))
                .andExpect(jsonPath("$.criteria.length()").value(1));

        JsonNode list = body(call(get("/admin/evaluation-templates"), Role.ADMIN, null).andExpect(status().isOk()));
        assertThat(list.findValuesAsText("id")).contains(id, "a1000000-0000-0000-0000-000000000001");

        call(delete("/admin/evaluation-templates/" + id + "?reason=Thu"), Role.ADMIN, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
        assertThat(templates.findById(UUID.fromString(id))).isEmpty();
    }

    @Test
    void usedTemplateKeepsCriteriaAndIsOnlyDeactivated() throws Exception {
        JsonNode created = body(call(post("/admin/evaluation-templates"), Role.ADMIN,
                template("NT12 Đã dùng", "INTERNSHIP", criterion("JAVA", "Java", 1))).andExpect(status().isCreated()));
        String id = created.path("id").asText();
        call(post("/evaluations"), Role.MENTOR, Map.of("templateId", id, "userId", UUID.randomUUID().toString(),
                "context", "INTERNSHIP")).andExpect(status().isCreated());

        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("NT12 Đã dùng", "INTERNSHIP", criterion("SQL", "SQL", 1))).andExpect(status().isConflict());
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("NT12 Đã dùng", "INTERVIEW", criterion("JAVA", "Java", 1))).andExpect(status().isConflict());
        // Đổi tên vẫn được, tiêu chí giữ nguyên id.
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("NT12 Đã dùng (2026)", "INTERNSHIP", criterion("JAVA", "Java", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inUse").value(true))
                .andExpect(jsonPath("$.criteria[0].id").value(created.path("criteria").get(0).path("id").asText()));

        call(delete("/admin/evaluation-templates/" + id), Role.ADMIN, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(false))
                .andExpect(jsonPath("$.deactivated").value(true));
        // Mẫu đã tắt không còn trong danh sách của mentor.
        JsonNode active = body(call(get("/evaluation-templates"), Role.MENTOR, null).andExpect(status().isOk()));
        assertThat(active.findValuesAsText("id")).doesNotContain(id);
    }

    @Test
    void duplicateSkillInCriteriaIsRejected() throws Exception {
        call(post("/admin/evaluation-templates"), Role.ADMIN, template("NT12 Trùng", "INTERNSHIP",
                criterion("JAVA", "A", 1), criterion("java", "B", 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        call(post("/admin/evaluation-templates"), Role.ADMIN, Map.of("name", "NT12 Rỗng", "context", "INTERNSHIP",
                "criteria", List.of())).andExpect(status().isBadRequest());
    }

    @Test
    void changeLogFailureRollsBackTheChange() throws Exception {
        doThrow(new ExternalUnavailableException("down")).when(changeLog).record(any(), any(), anyList(), any());
        call(post("/admin/evaluation-templates"), Role.ADMIN,
                template("NT12 Không lưu", "INTERNSHIP", criterion("JAVA", "Java", 1)))
                .andExpect(status().isServiceUnavailable());
        assertThat(templates.findAll()).noneMatch(t -> t.getName().equals("NT12 Không lưu"));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"CANDIDATE", "HR", "MENTOR", "STAFF"})
    void nonAdminGets403EvenWithInvalidBody(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(get("/admin/evaluation-templates"),
                post("/admin/evaluation-templates"), put("/admin/evaluation-templates/" + UUID.randomUUID()),
                delete("/admin/evaluation-templates/" + UUID.randomUUID()))) {
            call(request, role, Map.of()).andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/evaluation-templates")).andExpect(status().isUnauthorized());
    }

    @Test
    @SuppressWarnings("unchecked")
    void targetPositionCodeIsKeptWhenOmittedClearedWhenBlankAndSetWhenGiven() throws Exception {
        Map<String, Object> createBody = new HashMap<>(
                template("DG02 Mã vị trí", "INTERNSHIP", criterion("TESTING", "Kiểm thử", 1)));
        createBody.put("targetPositionCode", "tester");
        JsonNode created = body(call(post("/admin/evaluation-templates"), Role.ADMIN, createBody)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetPositionCode").value("TESTER")));
        String id = created.path("id").asText();

        ArgumentCaptor<List<ChangeLogClient.Change>> captor = ArgumentCaptor.forClass(List.class);
        verify(changeLog).record(eq(id), anyString(), captor.capture(), anyString());
        assertThat(captor.getValue())
                .contains(new ChangeLogClient.Change("targetPositionCode", null, "TESTER"));

        // Không gửi targetPositionCode -> giữ nguyên giá trị cũ, không ghi change-log cho trường này.
        reset(changeLog);
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("DG02 Mã vị trí", "INTERNSHIP", criterion("TESTING", "Kiểm thử", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetPositionCode").value("TESTER"));
        verify(changeLog).record(eq(id), anyString(), captor.capture(), anyString());
        assertThat(captor.getValue()).noneMatch(c -> "targetPositionCode".equals(c.field()));

        // Gửi chuỗi rỗng -> xoá mã vị trí về null.
        reset(changeLog);
        Map<String, Object> clearBody = new HashMap<>(
                template("DG02 Mã vị trí", "INTERNSHIP", criterion("TESTING", "Kiểm thử", 1)));
        clearBody.put("targetPositionCode", "");
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN, clearBody)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetPositionCode").value(nullValue()));
        verify(changeLog).record(eq(id), anyString(), captor.capture(), anyString());
        assertThat(captor.getValue())
                .contains(new ChangeLogClient.Change("targetPositionCode", "TESTER", null));

        // Gửi giá trị mới -> chuẩn hoá chữ hoa và ghi change-log.
        reset(changeLog);
        Map<String, Object> setBody = new HashMap<>(
                template("DG02 Mã vị trí", "INTERNSHIP", criterion("TESTING", "Kiểm thử", 1)));
        setBody.put("targetPositionCode", "fullstack");
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN, setBody)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetPositionCode").value("FULLSTACK"));
        verify(changeLog).record(eq(id), anyString(), captor.capture(), anyString());
        assertThat(captor.getValue())
                .contains(new ChangeLogClient.Change("targetPositionCode", null, "FULLSTACK"));

        call(get("/admin/evaluation-templates/" + id), Role.ADMIN, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetPositionCode").value("FULLSTACK"));
    }

    @Test
    void invalidTargetPositionCodeIs400() throws Exception {
        Map<String, Object> badChars = new HashMap<>(
                template("DG02 Mã sai", "INTERNSHIP", criterion("JAVA", "Java", 1)));
        badChars.put("targetPositionCode", "abc-1");
        call(post("/admin/evaluation-templates"), Role.ADMIN, badChars)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        Map<String, Object> tooLong = new HashMap<>(
                template("DG02 Mã sai", "INTERNSHIP", criterion("JAVA", "Java", 1)));
        tooLong.put("targetPositionCode", "A".repeat(101));
        call(post("/admin/evaluation-templates"), Role.ADMIN, tooLong)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(templates.findAll()).noneMatch(t -> t.getName().equals("DG02 Mã sai"));
    }

    @Test
    void templateUsedOnlyBySelfAssessmentIsDeactivatedNotDeleted() throws Exception {
        JsonNode created = body(call(post("/admin/evaluation-templates"), Role.ADMIN,
                template("DG02 Tự đánh giá dùng", "INTERNSHIP", criterion("JAVA", "Java", 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inUse").value(false)));
        String id = created.path("id").asText();
        UUID templateId = UUID.fromString(id);

        SelfAssessment assessment = new SelfAssessment();
        assessment.setUserId(UUID.randomUUID());
        assessment.setTemplateId(templateId);
        assessment.setSubmittedAt(Instant.now());
        selfAssessments.saveAndFlush(assessment);

        call(get("/admin/evaluation-templates/" + id), Role.ADMIN, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inUse").value(true));

        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("DG02 Tự đánh giá dùng", "INTERNSHIP", criterion("SQL", "SQL", 1)))
                .andExpect(status().isConflict());
        call(put("/admin/evaluation-templates/" + id), Role.ADMIN,
                template("DG02 Tự đánh giá dùng", "INTERVIEW", criterion("JAVA", "Java", 1)))
                .andExpect(status().isConflict());

        call(delete("/admin/evaluation-templates/" + id), Role.ADMIN, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(false))
                .andExpect(jsonPath("$.deactivated").value(true));
    }

    private static Map<String, Object> template(String name, String context, Map<?, ?>... criteria) {
        return Map.of("name", name, "context", context, "reason", "Thêm mẫu", "criteria", List.of(criteria));
    }

    private static Map<String, Object> criterion(String skillCode, String description, int weight) {
        return Map.of("skillCode", skillCode, "description", description, "weight", weight);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, Role role, Object body) throws Exception {
        request.header("Authorization", "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), role, null));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
