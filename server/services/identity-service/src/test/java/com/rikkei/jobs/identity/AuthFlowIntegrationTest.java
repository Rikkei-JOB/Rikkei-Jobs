package com.rikkei.jobs.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.dto.response.LmsTicketInfo;
import com.rikkei.jobs.identity.entity.PasswordResetToken;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.PasswordResetTokenRepository;
import com.rikkei.jobs.identity.repository.UserRepository;
import com.rikkei.jobs.identity.service.MailService;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:identity;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "app.dev-data.enabled=false",
            "app.lms.base-url=http://localhost:0",
            "app.mail.enabled=false"
        })
@AutoConfigureMockMvc
class AuthFlowIntegrationTest {

    private static final String PASSWORD = "Temp@1234";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired PasswordEncoder encoder;

    @Autowired com.rikkei.jobs.common.config.security.jwt.JwtUtils jwtUtils;

    @MockBean LmsClient lms;
    @MockBean MailService mail;

    @BeforeEach
    void clean() {
        db.update("delete from google_hr_requests");
        resetTokens.deleteAll();
        users.deleteAll();
    }

    @MockBean com.rikkei.jobs.identity.service.GoogleIdentity google;

    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    @Autowired com.rikkei.jobs.identity.service.InternalUserService internalUsers;

    private Map<String,String> profile() {
        return Map.of("fullName","Mai Anh","gender","NU","companyName","Rikkei","companyEmail","contact@company.test",
                "recruiterPhone","0912345678","companyPhone","0987654321","industry","CNTT",
                "companyType","TNHH","address","Ha Noi","website","https://company.test");
    }

    @Test
    void registrationNeedsCompleteProfileAndAdminApproval() throws Exception {
        String email = "signup@example.test";
        var body = Map.of("email",email,"password",PASSWORD,"confirmPassword",PASSWORD,"profile",profile());
        String path = "/auth/register-hr";
        postJson(path, Map.of("email",email,"password",PASSWORD,"confirmPassword",PASSWORD),null)
                .andExpect(status().isBadRequest());
        postJson(path,Map.of("email",email,"password",PASSWORD,"confirmPassword","Different1","profile",profile()),null)
                .andExpect(status().isBadRequest());
        postJson(path,body,null).andExpect(status().isAccepted());
        postJson(path,body,null).andExpect(status().isConflict());
        assertThat(db.queryForObject("select password_hash from google_hr_requests",String.class)).isNotEqualTo(PASSWORD);
        var login = Map.of("email",email,"password",PASSWORD);
        postJson("/auth/login",login,null).andExpect(status().isUnauthorized());
        var admin = adminToken();
        var review = pendingRequest(admin);
        var candidate = new User();
        candidate.setEmail("candidate-denied@example.test");
        candidate.setRole(Role.CANDIDATE);
        candidate.setFullName("Candidate");
        users.saveAndFlush(candidate);
        var candidateToken = jwtUtils.generateJwtToken(candidate.getId(),Role.CANDIDATE,null,false,candidate.getSessionVersion());
        postJson(review,Map.of("approve",false),candidateToken).andExpect(status().isForbidden());
        mvc.perform(get("/auth/hr-requests").header("Authorization","Bearer " + candidateToken))
                .andExpect(status().isForbidden());
        // STAFF cũng được xem hàng chờ duyệt (không đổi trạng thái yêu cầu).
        var staff = new User();
        staff.setEmail("staff-reviewer@example.test");
        staff.setRole(Role.STAFF);
        staff.setFullName("Staff");
        users.saveAndFlush(staff);
        var staffToken = jwtUtils.generateJwtToken(staff.getId(),Role.STAFF,null,false,staff.getSessionVersion());
        mvc.perform(get("/auth/hr-requests").header("Authorization","Bearer " + staffToken))
                .andExpect(status().isOk());
        var req = new com.rikkei.jobs.identity.dto.request.InternalCreateUserRequest();
        var company = UUID.randomUUID();
        req.setCompanyId(company);
        req.setRole(Role.HR);
        req.setFullName("Mai Anh");
        req.setEmail(email);
        internalUsers.createUser(req);
        postJson("/auth/login",login,null).andExpect(status().isUnauthorized());
        postJson(review,Map.of("approve",true,"companyId",company),admin).andExpect(status().isNoContent());
        postJson("/auth/login",login,null).andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("HR"));
        assertThat(db.queryForObject("select password_hash from google_hr_requests",String.class)).isNull();
    }

    private String adminToken() {
        var staff = new User();
        staff.setEmail("reviewer@staff.test");
        staff.setRole(Role.ADMIN);
        staff.setFullName("Reviewer");
        users.saveAndFlush(staff);
        return jwtUtils.generateJwtToken(staff.getId(), Role.ADMIN, null, false, staff.getSessionVersion());
    }

    private ResultActions googleRequest(String nonce, Map<String,?> payload) throws Exception {
        return mvc.perform(post("/auth/google").cookie(new jakarta.servlet.http.Cookie("__Host-rj-google", nonce))
                .contentType(MediaType.APPLICATION_JSON).header("X-Web-Session","1")
                .content(json.writeValueAsString(payload)));
    }

    private String pendingRequest(String token) throws Exception {
        var result = mvc.perform(get("/auth/hr-requests").header("Authorization","Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andReturn();
        return "/auth/hr-requests/" + json.readTree(result.getResponse().getContentAsString()).get(0).get("id").asText();
    }

    @Test
    void googleRequiresAdminAndRejectsPasswordAndOldSessionsWhilePending() throws Exception {
        var user = hrUser("linked@example.test", false);
        var old = loginToken(user.getEmail());
        var other = loginToken(hrUser("other@example.test", false).getEmail());
        var account = new com.rikkei.jobs.identity.service.GoogleIdentity.Account(user.getEmail(), "sub-one");
        when(google.verify(eq("sample"), anyString())).thenReturn(account);
        var basic = Map.of("credential","sample");
        googleRequest("first", basic).andExpect(status().isConflict());
        googleRequest("first", Map.of("credential","sample","password","wrong","profile",profile())).andExpect(status().isUnauthorized());
        googleRequest("first", Map.of("credential","sample","password",PASSWORD,"profile",profile())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GOOGLE_PENDING")).andExpect(jsonPath("$.accessToken").doesNotExist());
        googleRequest("again", basic).andExpect(status().isForbidden());
        postJson("/auth/login", Map.of("email",user.getEmail(),"password",PASSWORD), null).andExpect(status().isForbidden());
        mvc.perform(get("/auth/me").header("Authorization","Bearer " + old)).andExpect(status().isUnauthorized());
        var token = adminToken();
        var path = pendingRequest(token);
        var decision = Map.of("approve",true,"companyId",user.getCompanyId());
        postJson(path,decision,other).andExpect(status().isForbidden());
        postJson(path,Map.of("approve",true,"companyId",UUID.randomUUID()),token).andExpect(status().isConflict());
        postJson(path,decision,token).andExpect(status().isNoContent());
        postJson(path,decision,token).andExpect(status().isConflict());
        googleRequest("second",basic).andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("HR"))
                .andExpect(jsonPath("$.accessToken").value(org.hamcrest.Matchers.startsWith("web-")));
        googleRequest("second",basic).andExpect(status().isUnauthorized());
        when(google.verify("sample","third")).thenReturn(
                new com.rikkei.jobs.identity.service.GoogleIdentity.Account(user.getEmail(),"another"));
        googleRequest("third",basic).andExpect(status().isUnauthorized());
    }

    @Test
    void newGoogleAccountNeedsCompanyProvisionAndExplicitApproval() throws Exception {
        var account = new com.rikkei.jobs.identity.service.GoogleIdentity.Account("newhr@example.test", "new-hr");
        when(google.verify(eq("novel"),anyString())).thenReturn(account);
        var basic = Map.of("credential","novel");
        googleRequest("new-1",basic).andExpect(status().isConflict());
        googleRequest("new-1",Map.of("credential","novel","profile",profile()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("GOOGLE_PENDING"));
        assertThat(users.findByEmail(account.email())).isEmpty();
        var staff = adminToken();
        var path = pendingRequest(staff);
        var company = UUID.randomUUID();
        var approve = Map.of("approve",true,"companyId",company);
        postJson(path,approve,staff).andExpect(status().isConflict());
        var req = new com.rikkei.jobs.identity.dto.request.InternalCreateUserRequest();
        req.setCompanyId(company);
        req.setRole(Role.HR);
        req.setFullName("New HR");
        req.setEmail(account.email());
        internalUsers.createUser(req);
        googleRequest("new-2",basic).andExpect(status().isForbidden());
        postJson(path,approve,staff).andExpect(status().isNoContent());
        googleRequest("new-3",basic).andExpect(status().isOk()).andExpect(jsonPath("$.user.companyId").value(company.toString()));
    }

    @Test
    void adminRejectionNeverGrantsAccess() throws Exception {
        when(google.verify(eq("rejected"), anyString())).thenReturn(
            new com.rikkei.jobs.identity.service.GoogleIdentity.Account("refused@example.test","reject-sub"));
        googleRequest("reject1", Map.of("credential","rejected","profile",profile()))
                .andExpect(status().isForbidden());
        var staff = adminToken();
        postJson(pendingRequest(staff),Map.of("approve",false),staff).andExpect(status().isNoContent());
        googleRequest("reject2",Map.of("credential","rejected")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GOOGLE_REJECTED"));
    }

    @Test
    void googleRefusesOtherRolesAndLockedCompanies() throws Exception {
        var user = hrUser("blocked@example.test", false);
        when(google.verify(eq("sample"), org.mockito.ArgumentMatchers.isNull())).thenReturn(
                new com.rikkei.jobs.identity.service.GoogleIdentity.Account(user.getEmail(), "sub-blocked"));
        user.setCompanyLockedAt(Instant.now());
        users.save(user);
        postJson("/auth/google", Map.of("credential", "sample"), null).andExpect(status().isUnauthorized());
        user.setCompanyLockedAt(null);
        user.setRole(Role.ADMIN);
        users.save(user);
        postJson("/auth/google", Map.of("credential", "sample"), null).andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private ResultActions postJson(String url, Object body, String token) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(req);
    }

    private User hrUser(String email, boolean mustChange) {
        User u = new User();
        u.setEmail(email);
        u.setFullName("HR " + email);
        u.setRole(Role.HR);
        u.setCompanyId(UUID.randomUUID());
        u.setPasswordHash(encoder.encode(PASSWORD));
        u.setMustChangePassword(mustChange);
        return users.save(u);
    }

    private void stubTicket(String ticket, Role role, Instant issuedAt) {
        when(lms.verify(ticket))
                .thenReturn(Optional.of(new LmsTicketInfo("lms-1", "candidate1@rikkeijobs.test", "Candidate One", role, issuedAt)));
    }

    private String loginToken(String email) throws Exception {
        String body = postJson("/auth/login", Map.of("email", email, "password", PASSWORD), null)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return json.readTree(body).get("accessToken").asText();
    }

    // ---------- SSO ----------

    @Test
    void ssoCreatesUserWithMockRoleAndMeReturnsIt() throws Exception {
        stubTicket("t-1", Role.CANDIDATE, Instant.now());

        String body = postJson("/auth/sso", Map.of("ticket", "t-1"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("CANDIDATE"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = json.readTree(body).get("accessToken").asText();

        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CANDIDATE"))
                .andExpect(jsonPath("$.email").value("candidate1@rikkeijobs.test"));
        assertThat(users.findByLmsUserId("lms-1")).isPresent();
    }

    @Test
    void ssoSecondLoginReusesUser() throws Exception {
        stubTicket("t-a", Role.CANDIDATE, Instant.now());
        stubTicket("t-b", Role.CANDIDATE, Instant.now());

        postJson("/auth/sso", Map.of("ticket", "t-a"), null).andExpect(status().isOk());
        postJson("/auth/sso", Map.of("ticket", "t-b"), null).andExpect(status().isOk());

        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void reusedTicketIsRejected() throws Exception {
        stubTicket("t-2", Role.MENTOR, Instant.now());

        postJson("/auth/sso", Map.of("ticket", "t-2"), null).andExpect(status().isOk());
        postJson("/auth/sso", Map.of("ticket", "t-2"), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TICKET_ALREADY_USED"));
    }

    @Test
    void ticketOlderThan60SecondsIsRejectedAndNotConsumed() throws Exception {
        stubTicket("t-3", Role.CANDIDATE, Instant.now().minusSeconds(61));

        postJson("/auth/sso", Map.of("ticket", "t-3"), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TICKET_EXPIRED"));
        assertThat(users.count()).isZero();
    }

    @Test
    void unknownTicketIsRejected() throws Exception {
        when(lms.verify("nope")).thenReturn(Optional.empty());

        postJson("/auth/sso", Map.of("ticket", "nope"), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TICKET"));
    }

    @Test
    void ssoCannotSignInAsHr() throws Exception {
        stubTicket("t-4", Role.HR, Instant.now());

        postJson("/auth/sso", Map.of("ticket", "t-4"), null).andExpect(status().isUnauthorized());
    }

    @Test
    void ssoCannotTakeOverHrAccountByEmail() throws Exception {
        hrUser("candidate1@rikkeijobs.test", false);
        stubTicket("t-5", Role.CANDIDATE, Instant.now());

        postJson("/auth/sso", Map.of("ticket", "t-5"), null).andExpect(status().isUnauthorized());
    }

    // ---------- login / must change password ----------

    @Test
    void firstLoginMustChangePasswordAndOtherApisAreForbidden() throws Exception {
        hrUser("hr1@acme.test", true);

        String body = postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", PASSWORD), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = json.readTree(body).get("accessToken").asText();

        mvc.perform(get("/api/anything").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MUST_CHANGE_PASSWORD"));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        String changed = postJson("/auth/change-password", Map.of("oldPassword", PASSWORD, "newPassword", "Newpass99"), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").exists())
                .andReturn().getResponse().getContentAsString();
        // Token cấp lúc đăng nhập mang claim mustChangePassword (các service khác chặn bằng claim này), token mới thì không.
        assertThat(jwtUtils.getPrincipalFromJwtToken(token).isMustChangePassword()).isTrue();
        assertThat(jwtUtils.getPrincipalFromJwtToken(json.readTree(changed).get("accessToken").asText())
                .isMustChangePassword()).isFalse();

        // A password change revokes the old session across services.
        mvc.perform(get("/auth/session/status").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        String replacement = json.readTree(changed).get("accessToken").asText();
        mvc.perform(get("/auth/session/status").header("Authorization", "Bearer " + replacement))
                .andExpect(status().isNoContent());
        assertThat(users.findByEmail("hr1@acme.test").orElseThrow().getMustChangePassword()).isFalse();
    }

    @Test
    void jwtCarriesUserIdRoleAndCompanyId() throws Exception {
        User hr = hrUser("hr2@acme.test", false);
        String token = loginToken("hr2@acme.test");

        JsonNode payload = json.readTree(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertThat(payload.get("sub").asText()).isEqualTo(hr.getId().toString());
        assertThat(payload.get("role").asText()).isEqualTo("HR");
        assertThat(payload.get("companyId").asText()).isEqualTo(hr.getCompanyId().toString());
        assertThat(payload.get("exp").asLong() - payload.get("iat").asLong()).isEqualTo(15 * 60);
    }

    @Test
    void wrongPasswordFiveTimesLocksAccountEvenForCorrectPassword() throws Exception {
        hrUser("hr1@acme.test", false);

        for (int i = 0; i < 5; i++) {
            postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", "wrong-pass-1"), null)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", PASSWORD), null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.errors.minutesRemaining").value(15));
    }

    @Test
    void successfulLoginResetsFailedCounter() throws Exception {
        hrUser("hr1@acme.test", false);

        for (int i = 0; i < 4; i++) {
            postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", "wrong-pass-1"), null)
                    .andExpect(status().isUnauthorized());
        }
        postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", PASSWORD), null)
                .andExpect(status().isOk());
        assertThat(users.findByEmail("hr1@acme.test").orElseThrow().getFailedLoginCount()).isZero();

        // Four more wrong attempts still do not lock, because counting restarted from 0.
        for (int i = 0; i < 4; i++) {
            postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", "wrong-pass-1"), null)
                    .andExpect(status().isUnauthorized());
        }
        postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", PASSWORD), null)
                .andExpect(status().isOk());
    }

    @Test
    void lockExpiresAfterLockPeriod() throws Exception {
        User hr = hrUser("hr1@acme.test", false);
        hr.setFailedLoginCount(5);
        hr.setStatus(com.rikkei.jobs.identity.entity.UserStatus.LOCKED);
        hr.setLockedUntil(Instant.now().minusSeconds(1));
        users.save(hr);

        postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", PASSWORD), null)
                .andExpect(status().isOk());
    }

    @Test
    void unknownEmailGivesSameErrorAsWrongPassword() throws Exception {
        postJson("/auth/login", Map.of("email", "ghost@acme.test", "password", PASSWORD), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void protectedEndpointWithoutTokenIs401() throws Exception {
        mvc.perform(get("/auth/me")).andExpect(status().isUnauthorized());
    }

    // ---------- change password / policy / hashing ----------

    @Test
    void passwordIsStoredHashed() {
        User hr = hrUser("hr1@acme.test", false);

        String stored = users.findById(hr.getId()).orElseThrow().getPasswordHash();
        assertThat(stored).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(encoder.matches(PASSWORD, stored)).isTrue();
    }

    @Test
    void weakNewPasswordIsRejected() throws Exception {
        hrUser("hr1@acme.test", false);
        String token = loginToken("hr1@acme.test");

        for (String weak : new String[] {"short1", "onlyletters", "12345678"}) {
            postJson("/auth/change-password", Map.of("oldPassword", PASSWORD, "newPassword", weak), token)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors.newPassword").exists());
        }
    }

    @Test
    void changePasswordRejectsWrongOldPassword() throws Exception {
        hrUser("hr1@acme.test", false);
        String token = loginToken("hr1@acme.test");

        postJson("/auth/change-password", Map.of("oldPassword", "not-the-old-1", "newPassword", "Newpass99"), token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_OLD_PASSWORD"));
    }

    // ---------- forgot / reset ----------

    @Test
    void forgotPasswordAlwaysReturns200() throws Exception {
        postJson("/auth/forgot-password", Map.of("email", "ghost@acme.test"), null).andExpect(status().isOk());
        verify(mail, never()).sendPasswordReset(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void resetLinkWorksOnceAndThenReportsExpired() throws Exception {
        hrUser("hr1@acme.test", true);

        postJson("/auth/forgot-password", Map.of("email", "HR1@acme.test"), null).andExpect(status().isOk());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mail).sendPasswordReset(eq("hr1@acme.test"), anyString(), link.capture(), eq(30L));
        assertThat(link.getValue()).contains("/reset-password/");
        String token = link.getValue().substring(link.getValue().lastIndexOf('/') + 1);

        // The DB holds only a hash of the token.
        assertThat(resetTokens.findAll()).hasSize(1).allSatisfy(t -> assertThat(t.getTokenHash()).isNotEqualTo(token));

        postJson("/auth/reset-password", Map.of("token", token, "newPassword", "Brandnew123"), null)
                .andExpect(status().isOk());
        postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", "Brandnew123"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        postJson("/auth/reset-password", Map.of("token", token, "newPassword", "Another123"), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RESET_TOKEN_INVALID"));
    }

    @Test
    void expiredResetTokenIsRejected() throws Exception {
        hrUser("hr1@acme.test", false);
        postJson("/auth/forgot-password", Map.of("email", "hr1@acme.test"), null).andExpect(status().isOk());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mail).sendPasswordReset(anyString(), anyString(), link.capture(), anyLong());
        String token = link.getValue().substring(link.getValue().lastIndexOf('/') + 1);

        PasswordResetToken row = resetTokens.findAll().get(0);
        row.setExpiresAt(Instant.now().minusSeconds(1));
        resetTokens.save(row);

        postJson("/auth/reset-password", Map.of("token", token, "newPassword", "Brandnew123"), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RESET_TOKEN_INVALID"));
    }

    @Test
    void resetUnlocksLockedAccount() throws Exception {
        hrUser("hr1@acme.test", false);
        for (int i = 0; i < 5; i++) {
            postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", "wrong-pass-1"), null);
        }
        postJson("/auth/forgot-password", Map.of("email", "hr1@acme.test"), null).andExpect(status().isOk());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mail).sendPasswordReset(anyString(), anyString(), link.capture(), anyLong());
        String token = link.getValue().substring(link.getValue().lastIndexOf('/') + 1);

        postJson("/auth/reset-password", Map.of("token", token, "newPassword", "Brandnew123"), null)
                .andExpect(status().isOk());
        postJson("/auth/login", Map.of("email", "hr1@acme.test", "password", "Brandnew123"), null)
                .andExpect(status().isOk());
    }

    private String cookie(org.springframework.mock.web.MockHttpServletResponse response, String name) {
        return response.getHeaders("Set-Cookie").stream().filter(h -> h.startsWith(name + "="))
                .findFirst().orElseThrow().split(";", 2)[0].substring(name.length() + 1);
    }

    private org.springframework.test.web.servlet.ResultActions sessionPost(String action, String ref, String value)
            throws Exception {
        return mvc.perform(post("/auth/" + action).header("Authorization", "Bearer " + ref)
                .cookie(new jakarta.servlet.http.Cookie("__Host-rikkei-refresh", value)));
    }

    private org.springframework.mock.web.MockHttpServletResponse browserLogin(String email) throws Exception {
        return mvc.perform(post("/auth/login").header("X-Web-Session", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getResponse();
    }

    @Test
    void rotatingCookieRejectsReplayAndRevokesOnlyOneDevice() throws Exception {
        String email = "session@acme.test";
        hrUser(email, false);
        String second = loginToken(email);
        var login = browserLogin(email);
        String ref = json.readTree(login.getContentAsString()).path("accessToken").asText();
        String first = cookie(login, "__Host-rikkei-refresh");
        assertThat(login.getHeaders("Set-Cookie")).anySatisfy(h ->
                assertThat(h).contains("__Host-rikkei-refresh=", "Max-Age=604800", "HttpOnly", "Secure", "SameSite=Lax"));
        assertThat(login.getContentAsString()).doesNotContain(first);
        assertThat(db.queryForList("select refresh_hash from login_sessions", String.class))
                .allSatisfy(h -> assertThat(h).matches("[0-9a-f]{64}"));
        sessionPost("refresh", "web-" + UUID.randomUUID(), first).andExpect(status().isUnauthorized());
        var next = sessionPost("refresh", ref, first).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value(ref)).andReturn().getResponse();
        String rotated = cookie(next, "__Host-rikkei-refresh");
        String jwt = cookie(next, "__Host-rikkei").substring(ref.length() + 1);
        assertThat(rotated).isNotEqualTo(first);
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + jwt)).andExpect(status().isOk());
        sessionPost("refresh", ref, first).andExpect(status().isUnauthorized());
        sessionPost("refresh", ref, rotated).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/session/status").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + second)).andExpect(status().isOk());
    }

    @Test
    void logoutRevokesBothCredentialsEvenWithoutAccessCookie() throws Exception {
        String email = "logout@acme.test";
        hrUser(email, false);
        var login = browserLogin(email);
        String ref = json.readTree(login.getContentAsString()).path("accessToken").asText();
        String first = cookie(login, "__Host-rikkei-refresh");
        String jwt = cookie(login, "__Host-rikkei").substring(ref.length() + 1);
        var result = sessionPost("logout", ref, first).andExpect(status().isNoContent()).andReturn();
        assertThat(result.getResponse().getHeaders("Set-Cookie")).hasSize(2)
                .allSatisfy(h -> assertThat(h).contains("Max-Age=0"));
        sessionPost("refresh", ref, first).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + jwt)).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshCannotExtendDeadlineOrSurviveSessionVersionChange() throws Exception {
        String email = "expiry@acme.test";
        hrUser(email, false);
        var login = browserLogin(email);
        String ref = json.readTree(login.getContentAsString()).path("accessToken").asText();
        db.update("update login_sessions set expires_at = ?", java.sql.Timestamp.from(Instant.now().plusSeconds(300)));
        var next = sessionPost("refresh", ref, cookie(login, "__Host-rikkei-refresh"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(next.getHeaders("Set-Cookie")).noneMatch(h -> h.contains("Max-Age=604800"));
        db.update("update users set session_version = session_version+1");
        sessionPost("refresh", ref, cookie(next, "__Host-rikkei-refresh")).andExpect(status().isUnauthorized());
        var fresh = browserLogin(email);
        db.update("update login_sessions set expires_at = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(20)));
        sessionPost("refresh", json.readTree(fresh.getContentAsString()).path("accessToken").asText(),
                cookie(fresh, "__Host-rikkei-refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void directLogoutAndSessionRateLimit() throws Exception {
        String email = "limit@acme.test";
        hrUser(email, false);
        String token = loginToken(email);
        mvc.perform(post("/auth/logout").header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        var login = browserLogin(email);
        String ref = json.readTree(login.getContentAsString()).path("accessToken").asText();
        db.update("update login_sessions set refresh_count=10");
        sessionPost("refresh", ref, cookie(login, "__Host-rikkei-refresh")).andExpect(status().isTooManyRequests());
    }

    @Test
    void apiCookieRotatesAndAdminLockStopsRefresh() throws Exception {
        String email = "api-session@acme.test";
        User user = hrUser(email, false);
        var login = postJson("/auth/login", Map.of("email", email, "password", PASSWORD), null)
                .andExpect(status().isOk()).andReturn().getResponse();
        String first = cookie(login, "__Host-rikkei-refresh");
        String ref = first.substring(0, first.indexOf('.'));
        assertThat(ref).startsWith("api-");
        var next = sessionPost("refresh", ref, first).andExpect(status().isOk()).andReturn().getResponse();
        String jwt = json.readTree(next.getContentAsString()).path("accessToken").asText();
        assertThat(jwt).isNotEqualTo(json.readTree(login.getContentAsString()).path("accessToken").asText());
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + jwt)).andExpect(status().isOk());
        user.setLockedAt(Instant.now());
        users.save(user);
        sessionPost("refresh", ref, cookie(next, "__Host-rikkei-refresh")).andExpect(status().isUnauthorized());
    }
}
