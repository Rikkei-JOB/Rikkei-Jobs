package com.rikkei.jobs.company;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.config.AppProperties;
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
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;

/** sort=match trên GET /public/jobs (DN-04): xếp theo điểm khớp giảm dần, cắt trang trong bộ nhớ. */
class PublicJobMatchSortApiTest extends CompanyApiTestSupport {

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID REACT = UUID.fromString("00000000-0000-0000-0001-000000000002");
    private static final UUID CANDIDATE = UUID.randomUUID();

    private final LocalDate today = JobRules.today(Clock.systemUTC());

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AppProperties appProperties;

    private Company active;

    @BeforeEach
    void seed() {
        active = saveCompany("3000000001", CompanyStatus.ACTIVE);
        Instant now = Instant.now();

        Job a = job(active, "Java Backend Developer", "Hà Nội", now.minus(4, ChronoUnit.DAYS));
        jobSkills.save(new JobSkill(a.getId(), JAVA, true, 60));

        Job b = job(active, "Frontend Engineer", "TP. Hồ Chí Minh", now.minus(3, ChronoUnit.DAYS));
        jobSkills.save(new JobSkill(b.getId(), REACT, true, 50));
        jobSkills.save(new JobSkill(b.getId(), JAVA, false, 40));

        job(active, "Data Analyst", "Đà Nẵng", now.minus(2, ChronoUnit.DAYS));
        job(active, "QA Tester", "Đà Nẵng", now.minus(1, ChronoUnit.DAYS));

        when(profileSkills.verifiedScores(eq(CANDIDATE), anyString()))
                .thenReturn(Map.of(JAVA, new BigDecimal("60")));
    }

    @AfterEach
    void restoreLimit() {
        appProperties.getJobBoard().setMatchSortLimit(1000);
    }

    private Job job(Company company, String title, String city, Instant createdAt) {
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        job.setTitle(title);
        job.setDeadline(today.plusDays(10));
        job.setCity(city);
        job = jobs.save(job);
        jdbc.update("update company.jobs set created_at = ? where id = ?", Timestamp.from(createdAt), job.getId());
        return job;
    }

    private String candidateBearer() {
        return "Bearer " + token(CANDIDATE, Role.CANDIDATE);
    }

    @Test
    void sortMatchOrdersByScoreThenNewest() throws Exception {
        mvc.perform(get("/public/jobs").param("sort", "match").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title",
                        contains("Java Backend Developer", "Frontend Engineer", "QA Tester", "Data Analyst")))
                .andExpect(jsonPath("$.items[*].matchScore", contains(100, 30, 0, 0)));
    }

    @Test
    void sortMatchPaginates() throws Exception {
        String auth = candidateBearer();
        mvc.perform(get("/public/jobs").param("sort", "match").param("size", "2").param("page", "1")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer", "Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("sort", "match").param("size", "2").param("page", "2")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[*].title", contains("QA Tester", "Data Analyst")));
        mvc.perform(get("/public/jobs").param("sort", "match").param("size", "2").param("page", "3")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items", empty()));
    }

    @Test
    void sortMatchKeepsVisibilityRules() throws Exception {
        Company locked = saveCompany("3000000002", CompanyStatus.LOCKED);

        Job pending = saveJob(active.getId(), JobStatus.PENDING);
        pending.setTitle("JD chờ duyệt");
        pending.setDeadline(today.plusDays(10));
        jobs.save(pending);
        jobSkills.save(new JobSkill(pending.getId(), JAVA, true, 60));

        Job expired = saveJob(active.getId(), JobStatus.APPROVED);
        expired.setTitle("JD hết hạn");
        expired.setDeadline(today.minusDays(1));
        jobs.save(expired);
        jobSkills.save(new JobSkill(expired.getId(), JAVA, true, 60));

        Job ofLocked = saveJob(locked.getId(), JobStatus.APPROVED);
        ofLocked.setTitle("JD công ty bị khoá");
        ofLocked.setDeadline(today.plusDays(10));
        jobs.save(ofLocked);
        jobSkills.save(new JobSkill(ofLocked.getId(), JAVA, true, 60));

        mvc.perform(get("/public/jobs").param("sort", "match").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[*].title", not(hasItem("JD chờ duyệt"))))
                .andExpect(jsonPath("$.items[*].title", not(hasItem("JD hết hạn"))))
                .andExpect(jsonPath("$.items[*].title", not(hasItem("JD công ty bị khoá"))));
    }

    @Test
    void sortMatchRespectsFilters() throws Exception {
        String auth = candidateBearer();
        mvc.perform(get("/public/jobs").param("sort", "match").param("city", "hà nội")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("sort", "match").param("skillIds", REACT.toString())
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
    }

    @Test
    void guestSortMatchFallsBackToNewestOrder() throws Exception {
        mvc.perform(get("/public/jobs").param("sort", "match"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title",
                        contains("QA Tester", "Data Analyst", "Frontend Engineer", "Java Backend Developer")))
                .andExpect(jsonPath("$.items[0].matchScore").doesNotExist());

        verify(profileSkills, never()).verifiedScores(any(), anyString());
    }

    @Test
    void nonCandidateSortMatchFallsBackToNewestOrder() throws Exception {
        mvc.perform(get("/public/jobs").param("sort", "match")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(Role.STAFF)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title",
                        contains("QA Tester", "Data Analyst", "Frontend Engineer", "Java Backend Developer")))
                .andExpect(jsonPath("$.items[0].matchScore").doesNotExist());

        verify(profileSkills, never()).verifiedScores(any(), anyString());
    }

    @Test
    void sortMatchReturns503WhenProfileDown() throws Exception {
        when(profileSkills.verifiedScores(eq(CANDIDATE), anyString()))
                .thenThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE, "x"));

        mvc.perform(get("/public/jobs").param("sort", "match").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void candidateWithoutVerifiedSkillsFallsBackToNewestOrder() throws Exception {
        when(profileSkills.verifiedScores(eq(CANDIDATE), anyString())).thenReturn(Map.of());

        mvc.perform(get("/public/jobs").param("sort", "match").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title",
                        contains("QA Tester", "Data Analyst", "Frontend Engineer", "Java Backend Developer")))
                .andExpect(jsonPath("$.items[*].matchScore", contains(0, 0, 0, 0)));
    }

    @Test
    void matchSortLimitCapsRankedJobs() throws Exception {
        appProperties.getJobBoard().setMatchSortLimit(2);

        mvc.perform(get("/public/jobs").param("sort", "match").header(HttpHeaders.AUTHORIZATION, candidateBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].title", contains("QA Tester", "Data Analyst")));
    }

    @Test
    void invalidPagingIsRejectedBeforeScoring() throws Exception {
        String auth = candidateBearer();
        mvc.perform(get("/public/jobs").param("sort", "match").param("page", "0")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isBadRequest());
        verify(profileSkills, never()).verifiedScores(any(), anyString());

        mvc.perform(get("/public/jobs").param("sort", "foo").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isBadRequest());
        verify(profileSkills, never()).verifiedScores(any(), anyString());
    }
}
