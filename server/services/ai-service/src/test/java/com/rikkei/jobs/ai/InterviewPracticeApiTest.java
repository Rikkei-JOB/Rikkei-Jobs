package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.AiReply;
import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.CompanyMatchClient.JobInfo;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.repository.AiLogRepository;
import com.rikkei.jobs.ai.repository.AiUsageRepository;
import com.rikkei.jobs.ai.repository.InterviewPracticeRepository;
import com.rikkei.jobs.ai.repository.PracticeQuestionRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** AI-03: AI_PROVIDER=mock chạy đủ 5 câu; câu trống không gọi AI; sai JSON thì hỏi lại 1 lần rồi báo lỗi. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:aipractice;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.ai.provider=mock"
})
@AutoConfigureMockMvc
class InterviewPracticeApiTest {

    private static final UUID CANDIDATE = UUID.randomUUID();
    private static final UUID JOB = UUID.randomUUID();
    private static final String START = "{\"jobId\":\"" + JOB + "\"}";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired InterviewPracticeRepository practices;
    @Autowired PracticeQuestionRepository questions;
    @Autowired AiLogRepository logs;
    @Autowired AiUsageRepository usage;
    @MockBean CompanyMatchClient company;
    @SpyBean AiClient aiClient;

    @BeforeEach
    void setUp() {
        questions.deleteAll();
        practices.deleteAll();
        logs.deleteAll();
        usage.deleteAll();
        reset(aiClient);
        when(company.job(JOB)).thenReturn(new JobInfo(JOB, "Backend Java Developer", "Backend", "JUNIOR",
                "Xây dựng API cho hệ thống tuyển dụng.", "Biết Spring Boot, PostgreSQL."));
        when(company.skillMatches(eq(JOB), anyString())).thenReturn(List.of(
                new SkillMatch("Java", true, 60, new BigDecimal("82.00")),
                new SkillMatch("Spring Boot", true, 60, new BigDecimal("50")),
                new SkillMatch("PostgreSQL", false, 50, null)));
    }

    private String bearer(UUID user) {
        return "Bearer " + jwt.generateJwtToken(user, Role.CANDIDATE, null);
    }

    private ResultActions start(UUID user) throws Exception {
        return mvc.perform(post("/me/interview-practices").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(START));
    }

    private String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions answer(String practiceId, String questionId, String answer) throws Exception {
        return mvc.perform(post("/me/interview-practices/" + practiceId + "/questions/" + questionId + "/answer")
                .header("Authorization", bearer(CANDIDATE)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"answer\":" + (answer == null ? "null" : "\"" + answer + "\"") + "}"));
    }

    @Test
    void mockRunsAllFiveQuestionsAndHistoryKeepsEverything() throws Exception {
        String started = body(start(CANDIDATE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.jobTitle").value("Backend Java Developer"))
                .andExpect(jsonPath("$.questions.length()").value(5))
                .andExpect(jsonPath("$.questions[0].type").value("TECH"))
                .andExpect(jsonPath("$.questions[0].question").value(org.hamcrest.Matchers.containsString("Java")))
                .andExpect(jsonPath("$.questions[2].type").value("TECH"))
                .andExpect(jsonPath("$.questions[3].type").value("BEHAVIOR"))
                .andExpect(jsonPath("$.questions[4].order").value(5))
                .andExpect(jsonPath("$.questions[0].score").doesNotExist()));
        String id = JsonPath.read(started, "$.id");
        List<String> qids = JsonPath.read(started, "$.questions[*].id");

        for (String qid : qids) {
            answer(id, qid, "Em dùng Spring Boot dựng API, viết test và đo thời gian phản hồi trước sau khi tối ưu truy vấn.")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.score").value(5))
                    .andExpect(jsonPath("$.feedback").isNotEmpty())
                    .andExpect(jsonPath("$.suggestion").isNotEmpty());
        }
        mvc.perform(post("/me/interview-practices/" + id + "/finish").header("Authorization", bearer(CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.overallScore").value(5.0))
                .andExpect(jsonPath("$.summary").value(org.hamcrest.Matchers.startsWith("Điểm mạnh:")));

        mvc.perform(get("/me/interview-practices/" + id).header("Authorization", bearer(CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()").value(5))
                .andExpect(jsonPath("$.questions[4].answer").isNotEmpty())
                .andExpect(jsonPath("$.questions[4].score").value(5));
        mvc.perform(get("/me/interview-practices").header("Authorization", bearer(CANDIDATE)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].overallScore").value(5.0));
        // 1 lần sinh câu + 5 lần chấm + 1 lần tóm tắt
        assertThat(logs.findAll()).hasSize(7).allSatisfy(l -> assertThat(l.getFeature()).isEqualTo(AiFeature.PRACTICE));
        // Phiên đã kết thúc thì không trả lời được nữa.
        answer(id, qids.get(0), "lại").andExpect(status().isConflict());
    }

    @Test
    void blankAnswerIs400AndDoesNotCallAi() throws Exception {
        String started = body(start(CANDIDATE).andExpect(status().isCreated()));
        String id = JsonPath.read(started, "$.id");
        String qid = JsonPath.read(started, "$.questions[0].id");
        reset(aiClient);

        answer(id, qid, "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        answer(id, qid, "").andExpect(status().isBadRequest());
        answer(id, qid, null).andExpect(status().isBadRequest());

        verify(aiClient, never()).complete(anyString(), any());
        assertThat(questions.findById(UUID.fromString(qid)).orElseThrow().getAnswer()).isNull();
    }

    @Test
    void badJsonRetriesOnceThenFriendlyErrorAndSavesNothing() throws Exception {
        doReturn(new AiReply("Đây là 5 câu hỏi: 1. Java là gì?", 10, 10)).when(aiClient).complete(anyString(), any());

        start(CANDIDATE)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_BAD_FORMAT"))
                .andExpect(jsonPath("$.message").value("AI trả kết quả không đúng định dạng, vui lòng thử lại."));

        verify(aiClient, times(2)).complete(anyString(), any());
        assertThat(practices.count()).isZero();
    }

    @Test
    void badJsonOnceThenValidJsonSucceeds() throws Exception {
        doReturn(new AiReply("{\"questions\":[]}", 1, 1)).doCallRealMethod().when(aiClient).complete(anyString(), any());

        start(CANDIDATE).andExpect(status().isCreated()).andExpect(jsonPath("$.questions.length()").value(5));

        verify(aiClient, times(2)).complete(anyString(), any());
    }

    @Test
    void gradeWithBadJsonRetriesThenErrorAndQuestionStaysUnanswered() throws Exception {
        String started = body(start(CANDIDATE).andExpect(status().isCreated()));
        String id = JsonPath.read(started, "$.id");
        String qid = JsonPath.read(started, "$.questions[0].id");
        reset(aiClient);
        doReturn(new AiReply("```json\n{\"score\": 15, \"feedback\": \"x\", \"suggestion\": \"y\"}\n```", 1, 1))
                .when(aiClient).complete(anyString(), any());

        answer(id, qid, "Câu trả lời").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_BAD_FORMAT"));

        verify(aiClient, times(2)).complete(anyString(), any());
        assertThat(questions.findById(UUID.fromString(qid)).orElseThrow().getScore()).isNull();
        doCallRealMethod().when(aiClient).complete(anyString(), any());
        answer(id, qid, "Câu trả lời").andExpect(status().isOk());
    }

    @Test
    void openPracticeIsReusedAndOthersCannotSeeIt() throws Exception {
        String id = JsonPath.read(body(start(CANDIDATE).andExpect(status().isCreated())), "$.id");
        String again = JsonPath.read(body(start(CANDIDATE).andExpect(status().isCreated())), "$.id");
        assertThat(again).isEqualTo(id);
        assertThat(practices.count()).isEqualTo(1);

        UUID other = UUID.randomUUID();
        mvc.perform(get("/me/interview-practices/" + id).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/me/interview-practices").header("Authorization", bearer(other)))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void answeredQuestionIsNotGradedAgainAndFinishNeedsAllAnswers() throws Exception {
        String started = body(start(CANDIDATE).andExpect(status().isCreated()));
        String id = JsonPath.read(started, "$.id");
        String qid = JsonPath.read(started, "$.questions[0].id");

        answer(id, qid, "Trả lời lần đầu").andExpect(status().isOk());
        answer(id, qid, "Trả lời lần hai").andExpect(status().isConflict());
        mvc.perform(post("/me/interview-practices/" + id + "/finish").header("Authorization", bearer(CANDIDATE)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hrCannotUsePractice() throws Exception {
        mvc.perform(get("/me/interview-practices")
                        .header("Authorization", "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.HR, null)))
                .andExpect(status().isForbidden());
    }
}
