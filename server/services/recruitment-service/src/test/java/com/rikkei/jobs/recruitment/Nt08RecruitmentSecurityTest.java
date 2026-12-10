package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import com.rikkei.jobs.recruitment.client.CandidateIdentity;
import com.rikkei.jobs.recruitment.client.JobMatchClient;
import com.rikkei.jobs.recruitment.dto.contact.ContactDtos.ContactProfile;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.ResultActions;

/**
 * NT-08 · recruitment-service (ứng tuyển, xử lý đơn, kanban, phỏng vấn, offer, liên hệ ứng viên).
 *
 * <p>Đặt cùng package với {@link ContactIntegrationSupport} để dùng lại dữ liệu mồi của UT-03: email
 * {@code candidate-canary@example.test}, số {@code 0901234567}. Chạy trên PostgreSQL (Testcontainers), cần Docker.
 */
@Tag(Nt08Security.TAG)
class Nt08RecruitmentSecurityTest extends ContactIntegrationSupport {

    static final String CANARY_EMAIL = "candidate-canary@example.test";
    static final String CANARY_PHONE = "0901234567";

    @MockBean JobMatchClient match;

    UUID otherCandidate = UUID.randomUUID();

    @BeforeEach
    void nt08Fixtures() {
        when(match.get(any(), any(), anyString())).thenReturn(Optional.empty());
        // Ứng viên chưa ứng tuyển, hồ sơ công khai, có email/số điện thoại thật trong hệ thống.
        when(profiles.get(eq(otherCandidate), anyString()))
            .thenReturn(new ContactProfile(otherCandidate, "Ứng viên B", "PUBLIC"));
        when(identities.get(otherCandidate)).thenReturn(new CandidateIdentity(otherCandidate, "Ứng viên B",
            "other-canary@example.test"));
        when(contacts.phone(eq(otherCandidate), anyString())).thenReturn("0912345678");
    }

    String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ---------- Sai vai trò → 403 ----------

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.CANDIDATE, "/recruitment/hr/applications"),
            Arguments.of(Role.HR, "/recruitment/me/applications"),
            Arguments.of(Role.HR, "/recruitment/me/offers"),
            Arguments.of(Role.CANDIDATE, "/recruitment/staff/applications"),
            Arguments.of(Role.HR, "/staff/contact-requests"),
            Arguments.of(Role.MENTOR, "/staff/contact-access-logs"),
            Arguments.of(Role.CANDIDATE, "/recruitment/mentor/rounds"),
            Arguments.of(Role.STAFF, "/candidates/{user}/contact"),
            Arguments.of(Role.MENTOR, "/recruitment/jobs/{job}/board"));
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, String url) throws Exception {
        String path = url.replace("{user}", user.toString()).replace("{job}", job.toString());
        mvc.perform(get(path).header("Authorization", token(UUID.randomUUID(), role, role == Role.HR ? company : null)))
            .andExpect(status().isForbidden());
    }

    // ---------- Dữ liệu người khác → 404 ----------

    @Test
    void othersCannotReachAnApplication() throws Exception {
        UUID id = apply();
        // Ứng viên khác xem đơn đang nhận 403 thay vì 404: BUG-02, tái hiện ở Nt08RecruitmentKnownBugsTest.
        String otherHr = token(UUID.randomUUID(), Role.HR, UUID.randomUUID());
        mvc.perform(get("/recruitment/applications/" + id).header("Authorization", otherHr))
            .andExpect(status().isNotFound());
        mvc.perform(get("/recruitment/jobs/" + job + "/board").header("Authorization", otherHr))
            .andExpect(status().isNotFound());
        mvc.perform(get("/recruitment/applications/" + id + "/cv").header("Authorization", otherHr))
            .andExpect(status().isNotFound());
        // Đối chứng: chính ứng viên và HR của công ty vẫn xem được.
        mvc.perform(get("/recruitment/me/applications/" + id).header("Authorization", candidate()))
            .andExpect(status().isOk());
        mvc.perform(get("/recruitment/applications/" + id).header("Authorization", hr())).andExpect(status().isOk());
    }

    // ---------- Token xấu → 401 ----------

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, UUID.randomUUID(), Role.HR, UUID.randomUUID())
            .entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        mvc.perform(get("/recruitment/hr/applications").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/candidates/" + user + "/contact").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized());
    }

    // ---------- Không lộ liên hệ ----------

    /** Danh sách, chi tiết, kanban: HR không nhận email/số điện thoại, kể cả khi đã có quyền xem qua đơn ứng tuyển. */
    @Test
    void hrListsDetailAndBoardNeverCarryContact() throws Exception {
        UUID id = apply();
        for (String url : new String[] {"/recruitment/hr/applications", "/recruitment/hr/applications?jobId=" + job,
            "/recruitment/applications/" + id, "/recruitment/jobs/" + job + "/board",
            "/recruitment/applications/" + id + "/match"}) {
            String response = body(mvc.perform(get(url).header("Authorization", hr())).andExpect(status().isOk()));
            assertThat(response).as(url).doesNotContain(CANARY_EMAIL, CANARY_PHONE);
            Nt08Security.assertNoContact(response);
        }
    }

    /** Ứng viên chưa ứng tuyển và chưa được duyệt mở liên hệ: HR nhận 403, body không có email/số điện thoại. */
    @Test
    void contactStaysLockedUntilOpened() throws Exception {
        String locked = body(mvc.perform(get("/candidates/" + otherCandidate + "/contact").header("Authorization", hr()))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CONTACT_LOCKED")));
        assertThat(locked).doesNotContain("other-canary@example.test", "0912345678");
        String access = body(mvc.perform(get("/candidates/" + otherCandidate + "/contact-access")
                .header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.canSeeContact").value(false)));
        Nt08Security.assertNoContact(access);
        assertThat(count("contact_access_logs")).isZero();

        // Đối chứng: sau khi ứng tuyển (UT-03 coi là đã mở), HR thấy liên hệ và có nhật ký.
        apply();
        mvc.perform(get("/candidates/" + user + "/contact").header("Authorization", hr()))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.email").value(CANARY_EMAIL))
            .andExpect(jsonPath("$.phone").value(CANARY_PHONE));
        assertThat(count("contact_access_logs")).isEqualTo(1);
    }

    // ---------- SQL injection ở ô tìm của kanban ----------

    @Test
    void sqlInjectionInBoardSearchIsHarmless() throws Exception {
        apply();
        for (String payload : Nt08Security.SQL_INJECTION) {
            mvc.perform(get("/recruitment/jobs/" + job + "/board").param("q", payload).header("Authorization", hr()))
                .andExpect(status().isOk());
        }
        assertThat(count("applications")).isEqualTo(1);
    }

    // ---------- XSS ở thư giới thiệu ----------

    @Test
    void xssInCoverLetterIsStoredAsPlainText() throws Exception {
        String response = body(mvc.perform(post("/recruitment/jobs/" + job + "/apply").header("Authorization", candidate())
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("cvId", cv.toString(), "coverLetter", Nt08Security.XSS))))
            .andExpect(status().isCreated()));
        String id = json.readTree(response).path("id").asText();
        mvc.perform(get("/recruitment/applications/" + id).header("Authorization", hr()))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(jsonPath("$.coverLetter").value(Nt08Security.XSS));
    }

    // ---------- Tham số rác: luôn 4xx, không bao giờ 500 ----------

    @Test
    void malformedInputNeverCauses500() throws Exception {
        UUID id = apply();
        java.util.Map<String, String> cases = new java.util.LinkedHashMap<>();
        cases.put("/recruitment/hr/applications?page=0", hr());
        cases.put("/recruitment/hr/applications?size=100000", hr());
        cases.put("/recruitment/hr/applications?status=HACKED", hr());
        cases.put("/recruitment/hr/applications?jobId=khong-phai-uuid", hr());
        cases.put("/recruitment/applications/khong-phai-uuid", hr());
        cases.put("/recruitment/jobs/" + job + "/board?limit=-1", hr());
        cases.put("/recruitment/jobs/" + job + "/board?limit=100000", hr());
        cases.put("/recruitment/jobs/" + job + "/board?status=HACKED", hr());
        cases.put("/recruitment/jobs/" + job + "/board?q=" + "a".repeat(10_000), hr());
        cases.put("/recruitment/me/applications?size=0", candidate());
        cases.put("/recruitment/me/applications/" + id + "x", candidate());
        cases.put("/recruitment/companies/me/interviews?from=hom-qua&to=ngay-mai", hr());
        cases.put("/recruitment/companies/me/interviews", hr());
        cases.put("/staff/contact-access-logs?page=0", staff());
        cases.put("/staff/contact-requests?status=HACKED", staff());
        java.util.List<String> failures = new java.util.ArrayList<>();
        for (var c : cases.entrySet()) {
            int code = mvc.perform(get(c.getKey()).header("Authorization", c.getValue())).andReturn().getResponse()
                .getStatus();
            if (code >= 500) failures.add(c.getKey().substring(0, Math.min(90, c.getKey().length())) + " → " + code);
        }
        String broken = "{\"cvId\":";
        int badJson = mvc.perform(post("/recruitment/jobs/" + job + "/apply").header("Authorization", candidate())
            .contentType("application/json").content(broken)).andReturn().getResponse().getStatus();
        if (badJson >= 500) failures.add("JSON hỏng khi ứng tuyển → " + badJson);
        assertThat(failures).as("tham số sai phải trả 4xx").isEmpty();
    }

    // ---------- Ràng buộc DB ----------

    @Test
    void databaseRejectsInvalidRows() throws Exception {
        UUID id = apply();
        String insert = "insert into recruitment.applications(id, job_id, user_id, company_id, job_title, company_name, "
            + "cv_id, cv_snapshot_url, status, created_at, updated_at) values (?, ?, ?, ?, ?, 'A', ?, 'x', ?, now(), now())";
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), job, user, company, "JD", cv, "SUBMITTED"))
            .as("unique một đơn đang mở cho mỗi JD").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), UUID.randomUUID(), user, company, "JD", cv,
            "HACKED")).as("check trạng thái").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), UUID.randomUUID(), user, company, null, cv,
            "SUBMITTED")).as("not null job_title").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into recruitment.interview_rounds(id, application_id, round_no, "
            + "name, interviewer_email, result, created_at) values (?, ?, 1, 'Vòng 1', 'hr@test', 'PENDING', now())",
            UUID.randomUUID(), UUID.randomUUID()))
            .as("khoá ngoại vòng phỏng vấn → đơn").isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("insert into recruitment.interview_rounds(id, application_id, round_no, name, interviewer_email, "
            + "result, created_at) values (?, ?, 1, 'Vòng 1', 'hr@test', 'PENDING', now())", UUID.randomUUID(), id);
        assertThatThrownBy(() -> jdbc.update("insert into recruitment.interview_rounds(id, application_id, round_no, "
            + "name, interviewer_email, result, created_at) values (?, ?, 1, 'Trùng', 'hr@test', 'PENDING', now())",
            UUID.randomUUID(), id))
            .as("unique số vòng trong một đơn").isInstanceOf(DataIntegrityViolationException.class);
    }
}
