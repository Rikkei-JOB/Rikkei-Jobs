package com.rikkei.jobs.company;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.util.JobRules;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** Điểm khớp cho ứng viên đã đăng nhập trên GET /public/jobs ở sort=newest|salary (DN-04). */
class PublicJobMatchScoreApiTest extends CompanyApiTestSupport {

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID REACT = UUID.fromString("00000000-0000-0000-0001-000000000002");
    private static final UUID CANDIDATE = UUID.randomUUID();

    private final LocalDate today = JobRules.today(Clock.systemUTC());

    @Autowired private ObjectMapper json;

    private Job backend;
    private Job frontend;

    @BeforeEach
    void seed() {
        Company active = saveCompany("2000000001", CompanyStatus.ACTIVE);

        backend = job(active, "Java Backend Developer", today.plusDays(10), 15_000_000L, 25_000_000L, "Hà Nội");
        jobSkills.save(new JobSkill(backend.getId(), JAVA, true, 60));

        frontend = job(active, "Frontend Engineer", today, 30_000_000L, 45_000_000L, "TP. Hồ Chí Minh");
        jobSkills.save(new JobSkill(frontend.getId(), REACT, true, 50));
        jobSkills.save(new JobSkill(frontend.getId(), JAVA, false, 40));

        when(profileSkills.verifiedScores(eq(CANDIDATE), anyString()))
                .thenReturn(Map.of(JAVA, new BigDecimal("60")));
    }

    private Job job(Company company, String title, LocalDate deadline, Long min, Long max, String city) {
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        job.setTitle(title);
        job.setDeadline(deadline);
        job.setSalaryMin(min);
        job.setSalaryMax(max);
        job.setCity(city);
        return jobs.save(job);
    }

    private String candidateBearer() {
        return "Bearer " + token(CANDIDATE, Role.CANDIDATE);
    }

    @Test
    void candidateSeesMatchScoreOnList() throws Exception {
        mvc.perform(get("/public/jobs").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title=='Java Backend Developer')].matchScore", contains(100)))
                .andExpect(jsonPath("$.items[?(@.title=='Frontend Engineer')].matchScore", contains(30)));

        verify(profileSkills, times(1)).verifiedScores(eq(CANDIDATE), anyString());
    }

    @Test
    void candidateSeesMatchScoreWithSalarySort() throws Exception {
        mvc.perform(get("/public/jobs")
                        .param("sort", "salary")
                        .header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer", "Java Backend Developer")))
                .andExpect(jsonPath("$.items[?(@.title=='Java Backend Developer')].matchScore", contains(100)))
                .andExpect(jsonPath("$.items[?(@.title=='Frontend Engineer')].matchScore", contains(30)));

        verify(profileSkills, times(1)).verifiedScores(eq(CANDIDATE), anyString());
    }

    @Test
    void guestHasNoScoreAndProfileIsNotCalled() throws Exception {
        mvc.perform(get("/public/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].matchScore").doesNotExist())
                .andExpect(jsonPath("$.items[1].matchScore").doesNotExist());

        verify(profileSkills, never()).verifiedScores(any(), anyString());
    }

    @Test
    void nonCandidateRolesGetNoScore() throws Exception {
        for (Role role : List.of(Role.STAFF, Role.MENTOR)) {
            mvc.perform(get("/public/jobs").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(2))
                    .andExpect(jsonPath("$.items[0].matchScore").doesNotExist())
                    .andExpect(jsonPath("$.items[1].matchScore").doesNotExist());
        }

        verify(profileSkills, never()).verifiedScores(any(), anyString());
    }

    @Test
    void profileFailureKeepsListWithoutScores() throws Exception {
        when(profileSkills.verifiedScores(eq(CANDIDATE), anyString()))
                .thenThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE, "x"));

        mvc.perform(get("/public/jobs").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].matchScore").doesNotExist())
                .andExpect(jsonPath("$.items[1].matchScore").doesNotExist());
    }

    @Test
    void scoreEqualsDn06EndpointScore() throws Exception {
        String auth = candidateBearer();

        String backendBody = mvc.perform(get("/jobs/" + backend.getId() + "/match/me")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(100))
                .andReturn().getResponse().getContentAsString();
        int backendScore = json.readTree(backendBody).get("score").asInt();

        String frontendBody = mvc.perform(get("/jobs/" + frontend.getId() + "/match/me")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(30))
                .andReturn().getResponse().getContentAsString();
        int frontendScore = json.readTree(frontendBody).get("score").asInt();

        mvc.perform(get("/public/jobs").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title=='Java Backend Developer')].matchScore", contains(backendScore)))
                .andExpect(jsonPath("$.items[?(@.title=='Frontend Engineer')].matchScore", contains(frontendScore)));
    }

    @Test
    void scoredListRespectsFilters() throws Exception {
        mvc.perform(get("/public/jobs")
                        .param("city", "hà nội")
                        .header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")))
                .andExpect(jsonPath("$.items[0].matchScore").value(100));
    }
}
