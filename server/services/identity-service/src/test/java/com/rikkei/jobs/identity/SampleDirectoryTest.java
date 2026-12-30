package com.rikkei.jobs.identity;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.client.HttpLmsClient;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.config.AppProperties;
import com.rikkei.jobs.identity.dto.response.DevSsoTicketResponse;
import com.rikkei.jobs.identity.dto.response.LmsTicketInfo;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.UserRepository;
import com.rikkei.jobs.identity.service.SampleDirectory;
import com.rikkei.jobs.identity.service.SampleDirectory.SamplePage;
import com.rikkei.jobs.identity.service.SampleDirectory.SampleUser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:identity-sample;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "app.mail.enabled=false", "app.lms.dev-tickets.enabled=true",
        "LMS_SAMPLE_ENABLED=true", "LMS_SAMPLE_DEV_TICKETS=true"
})
@AutoConfigureMockMvc
class SampleDirectoryTest {
    private static final String ID = "lms-sample-demo-staff-0001";
    private static final String EMAIL = "demo-staff-0001@sample.rikkeijobs.test";
    private static final String CANDIDATE = UUID.randomUUID().toString();
    private static final String STAFF = UUID.randomUUID().toString();

    @Autowired SampleDirectory directory;
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @MockBean LmsClient lms;

    private void active(Role role) {
        var user = new SampleUser(ID, EMAIL, "Cán bộ", role);
        when(lms.sampleUsers(Map.of("id", ID))).thenReturn(Optional.of(new SamplePage(List.of(user), 1)));
    }

    @Test
    void unknownUser() throws Exception {
        assertTrue(directory.lookup("lms-unlisted-009").isEmpty());
        mvc.perform(post("/auth/dev/sso-ticket").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmsUserId\":\"lms-unlisted-009\"}")).andExpect(status().isUnauthorized());
        verify(lms, never()).issueTicket(anyString());
    }

    @Test
    void privateLookupSendsServiceKeyAndEncodesQueryValues() throws Exception {
        var campus = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var properties = new AppProperties();
        String key = UUID.randomUUID().toString();
        properties.getLms().setBaseUrl("http://127.0.0.1:" + campus.getAddress().getPort());
        properties.getLms().setServiceKey(key);
        campus.createContext("/lms/sso/sample-users", exchange -> {
            try (exchange) {
                if (!key.equals(exchange.getRequestHeaders().getFirst("X-Service-Key"))
                        || !"GET".equals(exchange.getRequestMethod())
                        || !"q=demo%26role%3DADMIN".equals(exchange.getRequestURI().getRawQuery())) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                byte[] page = """
                        {"items":[{"lmsUserId":"lms-other","email":"other@sample.rikkeijobs.test",
                         "fullName":"Mẫu","role":"MENTOR"}],"total":1}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, page.length);
                exchange.getResponseBody().write(page);
            }
        });
        campus.start();
        try {
            var result = new HttpLmsClient(properties).sampleUsers(Map.of("q", "demo&role=ADMIN"));
            assertEquals(Role.MENTOR, result.orElseThrow().items().getFirst().role());
        } finally {
            campus.stop(0);
        }
    }

    @Test
    void directoryForwardsBoundedFilters() throws Exception {
        when(lms.sampleUsers(Map.of("q", "demo", "role", "STAFF", "scenario", "NT", "page", 1, "size", 20)))
                .thenReturn(Optional.of(new SamplePage(List.of(new SampleUser(ID, EMAIL, "Cán bộ", Role.STAFF)), 21)));
        mvc.perform(get("/auth/dev/sample-users?q=demo&role=STAFF&scenario=NT&page=1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(21))
                .andExpect(jsonPath("$.items[0].lmsUserId").value(ID));
        mvc.perform(get("/auth/dev/sample-users?size=10000")).andExpect(status().isBadRequest());
    }

    @Test
    void adminCannotBeAdded() throws Exception {
        active(Role.ADMIN);
        assertTrue(directory.lookup(ID).isEmpty());
        mvc.perform(post("/auth/dev/sso-ticket").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmsUserId\":\"" + ID + "\"}")).andExpect(status().isUnauthorized());
        verify(lms, never()).issueTicket(anyString());
    }

    @Test
    void activeAccountCanGetDevTicket() throws Exception {
        active(Role.STAFF);
        when(lms.issueTicket(ID)).thenReturn(new DevSsoTicketResponse("issued", Instant.now()));
        mvc.perform(post("/auth/dev/sso-ticket").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmsUserId\":\"" + ID + "\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value("issued"));
    }

    @Nested
    class Protected {
        @Autowired MockMvc mvc;
        @Autowired LmsClient lms;

        @DynamicPropertySource
        static void passwords(DynamicPropertyRegistry registry) {
            var encoder = new BCryptPasswordEncoder(4);
            registry.add("app.lms.demo.hash", () -> encoder.encode(CANDIDATE));
            registry.add("app.lms.demo.staff-hash", () -> encoder.encode(STAFF));
        }

        @Test
        void protectedStaffUsesSeparateCredential() throws Exception {
            var user = new SampleUser(ID, EMAIL, "Cán bộ", Role.STAFF);
            when(lms.sampleUsers(Map.of("id", ID))).thenReturn(Optional.of(new SamplePage(List.of(user), 1)));
            String body = "{\"lmsUserId\":\"" + ID + "\",\"password\":\"%s\"}";
            mvc.perform(post("/auth/demo/sso").contentType(MediaType.APPLICATION_JSON)
                    .content(body.formatted(CANDIDATE))).andExpect(status().isUnauthorized());
            verify(lms, never()).issueProtectedTicket(anyString(), any());
            when(lms.issueProtectedTicket(ID, Role.STAFF)).thenReturn(new DevSsoTicketResponse("protected", Instant.now()));
            when(lms.verify("protected")).thenReturn(Optional.of(new LmsTicketInfo(
                    ID, EMAIL, user.fullName(), user.role(), Instant.now())));
            mvc.perform(post("/auth/demo/sso").contentType(MediaType.APPLICATION_JSON)
                    .content(body.formatted(STAFF))).andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("STAFF"));
        }

        @Test
        void cannotUseLocalEndpointsWithProtectedCredentials() throws Exception {
            mvc.perform(get("/auth/dev/sample-users")).andExpect(status().isNotFound());
            mvc.perform(post("/auth/dev/sso-ticket").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"lmsUserId\":\"lms-ad-001\"}")).andExpect(status().isNotFound());
            verifyNoInteractions(lms);
        }
    }

    private void verifyTicket(String ticket, Role role) {
        when(lms.verify(ticket)).thenReturn(Optional.of(new LmsTicketInfo(ID, EMAIL, "Cán bộ", role, Instant.now())));
    }

    @Test
    void exchangeChecksActiveMembershipAndRoleBeforeConsuming() throws Exception {
        verifyTicket("local", Role.STAFF);
        var request = post("/auth/sso").contentType(MediaType.APPLICATION_JSON).content("{\"ticket\":\"local\"}");
        mvc.perform(request).andExpect(status().isUnauthorized());
        active(Role.MENTOR);
        mvc.perform(request).andExpect(status().isUnauthorized());
        active(Role.STAFF);
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("STAFF"));
        mvc.perform(request).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TICKET_ALREADY_USED"));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "CANDIDATE"})
    void cannotLinkAnExistingAccountByEmail(Role existingRole) throws Exception {
        var existing = new User();
        String suffix = existingRole.name().toLowerCase(Locale.ROOT);
        existing.setEmail("conflict-" + suffix + "@sample.rikkeijobs.test");
        existing.setFullName("Existing account");
        existing.setRole(existingRole);
        users.saveAndFlush(existing);

        String ticket = "conflict-" + existingRole;
        var user = new SampleUser("lms-another-" + suffix, existing.getEmail(), "Candidate", Role.CANDIDATE);
        when(lms.sampleUsers(Map.of("id", user.lmsUserId()))).thenReturn(Optional.of(new SamplePage(List.of(user), 1)));
        when(lms.verify(ticket)).thenReturn(Optional.of(new LmsTicketInfo(
                user.lmsUserId(), user.email(), user.fullName(), user.role(), Instant.now())));
        mvc.perform(post("/auth/sso").contentType(MediaType.APPLICATION_JSON)
                .content("{\"ticket\":\"" + ticket + "\"}")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TICKET"));

        var unchanged = users.findById(existing.getId()).orElseThrow();
        assertNull(unchanged.getLmsUserId());
        assertEquals(existing.getEmail(), unchanged.getEmail());
        assertEquals(existing.getFullName(), unchanged.getFullName());
        assertEquals(existingRole, unchanged.getRole());
        assertTrue(users.findByLmsUserId(user.lmsUserId()).isEmpty());
    }

    @Test
    void legacyAccountStillLinksByEmail() throws Exception {
        var existing = new User();
        existing.setEmail("candidate3@rikkeijobs.test");
        existing.setFullName("Original account");
        existing.setRole(Role.CANDIDATE);
        users.saveAndFlush(existing);
        when(lms.verify("original")).thenReturn(Optional.of(new LmsTicketInfo(
                "lms-sv-003", existing.getEmail(), existing.getFullName(), existing.getRole(), Instant.now())));
        mvc.perform(post("/auth/sso").contentType(MediaType.APPLICATION_JSON)
                .content("{\"ticket\":\"original\"}")).andExpect(status().isOk());
        assertEquals(existing.getId(), users.findByLmsUserId("lms-sv-003").orElseThrow().getId());
    }
}
