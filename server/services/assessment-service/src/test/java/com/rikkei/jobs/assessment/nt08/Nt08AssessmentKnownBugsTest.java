package com.rikkei.jobs.assessment.nt08;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.client.ChangeLogClient;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08: tái hiện lỗi đã ghi trong docs/bugs.md (tag {@code nt08-bug}).
 * Cấu hình giống {@link Nt08AssessmentSecurityTest} để dùng chung Spring context.
 */
@Tag("nt08-bug")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_assessment;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET
})
@AutoConfigureMockMvc
class Nt08AssessmentKnownBugsTest {

    static final String TEMPLATE = Nt08AssessmentSecurityTest.TEMPLATE;
    static final String CRITERION_JAVA = Nt08AssessmentSecurityTest.CRITERION_JAVA;

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EvaluationRepository evaluations;
    @MockBean ChangeLogClient changeLog;

    @AfterEach
    void cleanUp() {
        evaluations.deleteAll();
    }

    /**
     * BUG-10: mentor ghi và nộp được phiếu cho userId bất kỳ (không phải ứng viên, không được phân công). Phiếu đã nộp
     * hiện trên hồ sơ ứng viên cho HR. Mong đợi: kiểm userId là ứng viên và mentor được giao (theo đợt/vòng phỏng vấn).
     */
    @Test
    void bug10UnassignedMentorCannotCreateEvaluation() throws Exception {
        long before = evaluations.count();
        String mentor = "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.MENTOR, null);
        String body = """
            {"templateId":"%s","userId":"%s","context":"INTERNSHIP","batchId":"%s","overallComment":"Phiếu giả",
             "scores":[{"criterionId":"%s","score":10,"comment":"Kém"}]}
            """.formatted(TEMPLATE, UUID.randomUUID(), UUID.randomUUID(), CRITERION_JAVA);
        mvc.perform(post("/evaluations").header("Authorization", mentor)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().is4xxClientError());
        org.assertj.core.api.Assertions.assertThat(evaluations.count()).isEqualTo(before);
    }
}
