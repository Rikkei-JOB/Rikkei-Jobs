package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.ProfileCvClient;
import com.rikkei.jobs.ai.client.ProfileCvClient.Cv;
import com.rikkei.jobs.ai.client.ProfileCvClient.Item;
import com.rikkei.jobs.ai.client.ProfileCvClient.Section;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.exception.ExternalUnavailableException;
import com.rikkei.jobs.ai.repository.AiDraftRepository;
import com.rikkei.jobs.ai.repository.AiLogRepository;
import com.rikkei.jobs.ai.repository.AiUsageRepository;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** AI-02: AI_PROVIDER=mock, mock cố ý chèn kỹ năng và con số không có trong hồ sơ. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:aicv;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.ai.provider=mock",
    "app.ai.mock-cv-extra=Thành thạo Kubernetes, giảm 45% thời gian."
})
@AutoConfigureMockMvc
class CvWriteApiTest {

    private static final UUID CANDIDATE = UUID.randomUUID();
    private static final UUID CV = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID EMPTY_PROJECT = UUID.randomUUID();
    private static final UUID JOB = UUID.randomUUID();
    private static final String SUMMARY = "{\"section\":\"SUMMARY\"}";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired AiDraftRepository drafts;
    @Autowired AiLogRepository logs;
    @Autowired AiUsageRepository usage;
    @MockBean ProfileCvClient profile;
    @MockBean CompanyMatchClient company;
    @SpyBean AiClient aiClient;

    @BeforeEach
    void setUp() {
        drafts.deleteAll();
        logs.deleteAll();
        usage.deleteAll();
        reset(aiClient);
        when(profile.cv(eq(CV), anyString())).thenReturn(new Cv(CV, "Java Developer", List.of(
                new Section("SKILLS", true, List.of(
                        new Item(UUID.randomUUID(), "Java", "Backend", null, "Đã xác thực · 82 điểm · Tốt", true, true),
                        new Item(UUID.randomUUID(), "Docker", "DevOps", null, "Tự khai · 70 điểm", false, true))),
                new Section("PROJECTS", true, List.of(
                        new Item(PROJECT, "Cổng tuyển dụng", "Backend", "06/2026 – 08/2026",
                                "Công nghệ: Java, SQL\nLiên hệ a@b.com", false, true),
                        new Item(EMPTY_PROJECT, "Dự án trống", null, null, null, false, false))),
                new Section("EDUCATION", false, List.of(
                        new Item(UUID.randomUUID(), "Trường đã tắt", null, null, null, null, true))))));
        when(profile.skillNames()).thenReturn(List.of("Java", "SQL", "Docker", "Kubernetes"));
        when(company.jobSkills(eq(JOB), anyString())).thenReturn(List.of("SQL", "Kubernetes"));
    }

    private String bearer(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }

    private ResultActions write(String body) throws Exception {
        return mvc.perform(post("/cvs/" + CV + "/ai-write").header("Authorization", bearer(CANDIDATE, Role.CANDIDATE))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String writeAndGetId(String body) throws Exception {
        return JsonPath.read(write(body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.id");
    }

    private ResultActions act(String id, String action) throws Exception {
        return mvc.perform(post("/ai-drafts/" + id + "/" + action).header("Authorization", bearer(CANDIDATE, Role.CANDIDATE)));
    }

    private String prompt() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(aiClient).complete(captor.capture(), any());
        return captor.getValue();
    }

    @Test
    void mockWritesSummaryAndInventedDetailsAreWarned() throws Exception {
        write(SUMMARY)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.output").value("Ứng viên vị trí Java Developer có kỹ năng đã được xác thực: Java. "
                        + "Tham gia Cổng tuyển dụng với vai trò Backend. Thành thạo Kubernetes, giảm 45% thời gian."))
                .andExpect(jsonPath("$.warnings.length()").value(2))
                .andExpect(jsonPath("$.warnings[0].type").value("SKILL"))
                .andExpect(jsonPath("$.warnings[0].value").value("Kubernetes"))
                .andExpect(jsonPath("$.warnings[1].type").value("NUMBER"))
                .andExpect(jsonPath("$.warnings[1].value").value("45%"));
        assertThat(logs.findAll()).singleElement().satisfies(l -> assertThat(l.getFeature()).isEqualTo(AiFeature.CV));
    }

    @Test
    void promptHasOnlyVerifiedShownAndMaskedData() throws Exception {
        writeAndGetId(SUMMARY);

        assertThat(prompt()).contains("Java (82 điểm · Tốt)", "Cổng tuyển dụng", "[EMAIL]", "tối đa 60 từ", "2 đến 3 câu")
                .doesNotContain("Mỗi dòng một việc", "Docker", "Trường đã tắt", "Dự án trống", "a@b.com");
        assertThat(drafts.findAll().get(0).getInputSnapshot().evidence()).contains("[EMAIL]").doesNotContain("a@b.com");
    }

    @Test
    void jobEmphasizesOnlySkillsTheProfileHasAndMissingSkillIsStillWarned() throws Exception {
        write("{\"section\":\"SUMMARY\",\"jobId\":\"" + JOB + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jobId").value(JOB.toString()))
                .andExpect(jsonPath("$.warnings[0].value").value("Kubernetes"));

        assertThat(prompt()).contains("nhà tuyển dụng cần: SQL.").doesNotContain("Kubernetes");
    }

    @Test
    void projectDraftUsesOnlyThatProjectAndAcceptWritesItToTheCv() throws Exception {
        String id = writeAndGetId("{\"section\":\"PROJECT\",\"projectId\":\"" + PROJECT + "\"}");
        assertThat(prompt()).contains("Công nghệ: Java, SQL", "1 đến 4 dòng", "Mỗi dòng một việc")
                .doesNotContain("Kỹ năng đã xác thực", "2 đến 3 câu");

        act(id, "accept").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));

        verify(profile).saveText(eq(CV), eq(PROJECT), eq("Tham gia Cổng tuyển dụng với vai trò Backend.\nSử dụng Java, SQL.\n"
                + "Thành thạo Kubernetes, giảm 45% thời gian."), anyString());
        act(id, "accept").andExpect(status().isConflict());
        act(id, "discard").andExpect(status().isConflict());
    }

    @Test
    void discardLeavesTheCvUntouchedAndHistoryKeepsEveryDraft() throws Exception {
        String first = writeAndGetId(SUMMARY);
        String second = writeAndGetId(SUMMARY);
        act(first, "discard").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISCARDED"));

        verify(profile, never()).saveText(any(), any(), any(), any());
        mvc.perform(get("/cvs/" + CV + "/ai-drafts").header("Authorization", bearer(CANDIDATE, Role.CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[0].status").value("DRAFT"))
                .andExpect(jsonPath("$[1].status").value("DISCARDED"));
    }

    @Test
    void failedCvWriteKeepsTheDraftOpen() throws Exception {
        String id = writeAndGetId(SUMMARY);
        doThrow(new ExternalUnavailableException("x")).when(profile).saveText(any(), isNull(), any(), any());

        act(id, "accept").andExpect(status().isServiceUnavailable());
        act(id, "discard").andExpect(status().isOk());
    }

    @Test
    void badInputDoesNotSpendAnAiCall() throws Exception {
        write("{}").andExpect(status().isBadRequest());
        write("{\"section\":\"PROJECT\"}").andExpect(status().isBadRequest());
        write("{\"section\":\"SUMMARY\",\"projectId\":\"" + PROJECT + "\"}").andExpect(status().isBadRequest());
        write("{\"section\":\"PROJECT\",\"projectId\":\"" + EMPTY_PROJECT + "\"}").andExpect(status().isBadRequest());
        write("{\"section\":\"PROJECT\",\"projectId\":\"" + UUID.randomUUID() + "\"}").andExpect(status().isNotFound());
        when(profile.cv(eq(CV), anyString())).thenReturn(new Cv(CV, null, List.of()));
        write(SUMMARY).andExpect(status().isBadRequest());
        when(profile.cv(eq(CV), anyString())).thenThrow(new ResourceNotFoundException("x"));
        write(SUMMARY).andExpect(status().isNotFound());

        verify(aiClient, never()).complete(anyString(), any());
        assertThat(drafts.count()).isZero();
    }

    @Test
    void modelErrorIs503AndSavesNothing() throws Exception {
        doThrow(new IllegalStateException("boom")).when(aiClient).complete(anyString(), any());

        write(SUMMARY).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
        assertThat(drafts.count()).isZero();
    }

    @Test
    void onlyTheOwnerCandidateCanUseDrafts() throws Exception {
        String id = writeAndGetId(SUMMARY);
        String other = bearer(UUID.randomUUID(), Role.CANDIDATE);

        mvc.perform(post("/ai-drafts/" + id + "/accept").header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(post("/ai-drafts/" + id + "/discard").header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get("/cvs/" + CV + "/ai-drafts").header("Authorization", other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/cvs/" + CV + "/ai-drafts").header("Authorization", bearer(CANDIDATE, Role.HR)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/cvs/" + CV + "/ai-drafts")).andExpect(status().isUnauthorized());
    }
}
