package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.JobApplicationClient;
import com.rikkei.jobs.recruitment.client.CompanyInterviewerClient;
import com.rikkei.jobs.recruitment.dto.integration.CompanyInterviewer;
import com.rikkei.jobs.recruitment.client.HrAccountStatusClient;
import com.rikkei.jobs.recruitment.client.ProfileCvClient;
import com.rikkei.jobs.recruitment.client.CandidateContactClient;
import com.rikkei.jobs.recruitment.client.MentorIdentityClient;
import com.rikkei.jobs.recruitment.dto.integration.CvPdf;
import com.rikkei.jobs.recruitment.dto.integration.JobApplicationContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.recruitment.outbox-enabled=false", "app.recruitment.interview-jobs-enabled=false", "app.jwt.secret=test_secret_test_secret_test_secret_test_secret", "app.recruitment.cv-storage-dir=target/ut01-snapshots"})
@AutoConfigureMockMvc
abstract class ApplicationIntegrationSupport {
    private static PostgreSQLContainer<?> postgres;
    static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @MockBean JobApplicationClient jobs;
    @MockBean CompanyInterviewerClient interviewers;
    @MockBean com.rikkei.jobs.recruitment.client.JobOfferLocationClient locations;
    @MockBean HrAccountStatusClient hrAccounts;
    @MockBean ProfileCvClient cvs;
    @MockBean CandidateContactClient contacts;
    @MockBean MentorIdentityClient mentors;
    @MockBean Clock clock;
    UUID user = UUID.randomUUID(), job = UUID.randomUUID(), company = UUID.randomUUID(), cv = UUID.randomUUID();

    @DynamicPropertySource static synchronized void database(DynamicPropertyRegistry properties) {
        // Many cached Spring contexts share one test PostgreSQL instance.
        properties.add("spring.datasource.hikari.maximum-pool-size", () -> 5);
        properties.add("spring.datasource.hikari.minimum-idle", () -> 0);
        String url = System.getenv("UT01_TEST_DB_URL");
        if (url == null || url.isBlank()) {
            if (postgres == null) { postgres = new PostgreSQLContainer<>("postgres:16-alpine"); postgres.start(); }
            properties.add("spring.datasource.url", postgres::getJdbcUrl);
            properties.add("spring.datasource.username", postgres::getUsername);
            properties.add("spring.datasource.password", postgres::getPassword);
        } else {
            properties.add("spring.datasource.url", () -> url);
            properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("UT01_TEST_DB_USER", "postgres"));
            properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("UT01_TEST_DB_PASSWORD", ""));
        }
    }

    @BeforeEach void resetData() {
        jdbc.update("delete from recruitment.google_oauth_attempts");
        jdbc.update("delete from recruitment.company_google_connections");
        jdbc.update("delete from recruitment.google_oauth_audit");
        jdbc.update("update recruitment.google_oauth_settings set enabled=false,client_id=null,secret_cipher=null,revision=0,credential_generation=0 where id=1");
        jdbc.update("delete from recruitment.contact_access_logs");
        jdbc.update("delete from recruitment.contact_requests");
        jdbc.update("delete from recruitment.employment_records");
        jdbc.update("delete from recruitment.offers");
        jdbc.update("delete from recruitment.application_status_notification_outbox");
        jdbc.update("delete from recruitment.interview_notification_outbox");
        jdbc.update("delete from recruitment.interview_schedules");
        jdbc.update("delete from recruitment.meet_room_provisions");
        jdbc.update("delete from recruitment.interview_slots");
        jdbc.update("delete from recruitment.interview_round_revisions");
        jdbc.update("delete from recruitment.interview_rounds");
        jdbc.update("delete from recruitment.application_notification_outbox");
        jdbc.update("delete from recruitment.application_status_history");
        // DN-03: lời mời trỏ sang applications nên phải xoá trước; thông báo tự rơi theo ON DELETE CASCADE.
        jdbc.update("delete from recruitment.candidate_notifications");
        jdbc.update("delete from recruitment.job_invitations");
        jdbc.update("delete from recruitment.invitation_pref_levels");
        jdbc.update("delete from recruitment.invitation_prefs");
        jdbc.update("delete from recruitment.invitation_blocks");
        jdbc.update("delete from recruitment.applications");
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        for (String email : List.of("a@example.test", "hr@example.test", "interviewer@example.test", "mentor@example.test", "other@example.test")) {
            UUID id = interviewerId(email);
            when(interviewers.resolve(company, id)).thenReturn(new CompanyInterviewer(id, email));
        }
        when(hrAccounts.state(any(UUID.class), any(UUID.class))).thenReturn(HrAccountStatusClient.State.ACTIVE);
        when(contacts.phone(any(UUID.class), anyString())).thenReturn(null);
        when(jobs.getContext(job)).thenReturn(context("APPROVED", NOW.plusSeconds(3600), false));
        when(locations.getLocation(job, company)).thenReturn(new com.rikkei.jobs.recruitment.dto.integration.JobOfferLocation(
            job, company, UUID.randomUUID(), "Trụ sở", "123 Đường mới", "Hà Nội", "ACTIVE"));
        when(cvs.exportOwnedPdf(eq(cv), anyString())).thenReturn(new CvPdf("%PDF-1.7\noriginal-cv".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    JobApplicationContext context(String status, Instant deadline, boolean locked) {
        return new JobApplicationContext(job, company, "Java Developer", "Company A", status, deadline, locked, List.of("hr@company.test", "hr@company.test"));
    }
    String token(UUID id, Role role, UUID companyId) { return "Bearer " + jwt.generateJwtToken(id, role, companyId); }
    static UUID interviewerId(String email) {
        return UUID.nameUUIDFromBytes(email.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    String candidate() { return token(user, Role.CANDIDATE, null); }
    String body() { return "{\"cvId\":\"" + cv + "\",\"coverLetter\":\"Xin chào\"}"; }
    UUID apply() throws Exception {
        String response = mvc.perform(post("/recruitment/jobs/" + job + "/apply").header("Authorization", candidate())
            .contentType("application/json").content(body())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(response).get("id").asText());
    }
    int count(String table) { return jdbc.queryForObject("select count(*) from recruitment." + table, Integer.class); }
    void confirmEndedInterview(UUID roundId) {
        UUID slotId = UUID.randomUUID();
        jdbc.update("insert into recruitment.interview_slots(id,round_id,proposal_id,start_at,end_at,status,created_at) values (?,?,?,?,?,'PICKED',?)",
            slotId, roundId, UUID.randomUUID(), java.sql.Timestamp.from(NOW.minusSeconds(1800)), java.sql.Timestamp.from(NOW), java.sql.Timestamp.from(NOW.minusSeconds(3600)));
        jdbc.update("""
            insert into recruitment.interview_schedules(id,round_id,slot_id,meet_url,status,candidate_id,candidate_email,interviewer_email,created_at)
            select ?,r.id,?,'https://meet.test/ended','SCHEDULED',a.user_id,'candidate@example.test',r.interviewer_email,?
            from recruitment.interview_rounds r join recruitment.applications a on a.id=r.application_id where r.id=?
            """, UUID.randomUUID(), slotId, java.sql.Timestamp.from(NOW.minusSeconds(3600)), roundId);
    }
}
