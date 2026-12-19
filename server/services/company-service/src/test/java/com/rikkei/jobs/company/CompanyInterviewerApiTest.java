package com.rikkei.jobs.company;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.client.IdentityUserStatus;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.internal.service-key=test-internal-key")
class CompanyInterviewerApiTest extends CompanyApiTestSupport {
    @Test void listsOnlyActiveInterviewersFromCurrentCompany() throws Exception {
        var company = saveCompany("0100000301", CompanyStatus.ACTIVE);
        var other = saveCompany("0100000302", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        linkHr(HR2, company.getId());
        UUID locked = UUID.randomUUID(), foreign = UUID.randomUUID(), missing = UUID.randomUUID();
        UUID changedRole = UUID.randomUUID(), moved = UUID.randomUUID();
        linkHr(changedRole, company.getId());
        linkHr(moved, company.getId());
        linkHr(locked, company.getId());
        linkHr(foreign, other.getId());
        linkHr(missing, company.getId());
        when(identity.lookupUsers(anyList())).thenReturn(List.of(
            account(HR1, "hr@example.test", "ACTIVE", Role.HR, company.getId()),
            account(HR2, "", "ACTIVE", Role.HR, company.getId()),
            account(locked, "locked@example.test", "LOCKED", Role.HR, company.getId()),
            account(foreign, "other@example.test", "ACTIVE", Role.HR, other.getId()),
            account(changedRole, "mentor@example.test", "ACTIVE", Role.MENTOR, company.getId()),
            account(moved, "moved@example.test", "ACTIVE", Role.HR, other.getId())));

        mvc.perform(get("/companies/me/interviewers").header("Authorization", "Bearer " + token(HR1, Role.HR)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(HR1.toString()))
            .andExpect(jsonPath("$[0].email").value("hr@example.test"));
        mvc.perform(get("/companies/me/interviewers").header("Authorization", "Bearer " + token(Role.MENTOR)))
            .andExpect(status().isForbidden());
    }

    @Test void listsRosterAcrossIdentityBatchBoundary() throws Exception {
        var company = saveCompany("0100000303", CompanyStatus.ACTIVE);
        var ids = IntStream.rangeClosed(1, 101).mapToObj(index -> new UUID(0, index)).toList();
        ids.forEach(id -> linkHr(id, company.getId()));
        when(identity.lookupUsers(anyList())).thenAnswer(invocation -> {
            List<UUID> batch = invocation.getArgument(0);
            org.assertj.core.api.Assertions.assertThat(batch).hasSizeLessThanOrEqualTo(100);
            return batch.stream().map(id -> account(id, id + "@example.test", "ACTIVE", Role.HR, company.getId())).toList();
        });
        mvc.perform(get("/companies/me/interviewers").header("Authorization", "Bearer " + token(ids.getFirst(), Role.HR)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(101));
    }

    @Test void resolvesOnlyEligibleInterviewersWithInternalKey() throws Exception {
        var company = saveCompany("0100000304", CompanyStatus.ACTIVE);
        var other = saveCompany("0100000305", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        linkHr(HR2, company.getId());
        when(identity.lookupUsers(List.of(HR1))).thenReturn(List.of(account(HR1, "hr@example.test", "ACTIVE", Role.HR, company.getId())));
        when(identity.lookupUsers(List.of(HR2))).thenReturn(List.of(account(HR2, "hr2@example.test", "LOCKED", Role.HR, company.getId())));
        String path = "/internal/companies/{companyId}/interviewers/{interviewerId}";
        mvc.perform(get(path, company.getId(), HR1)).andExpect(status().isUnauthorized());
        mvc.perform(get(path, company.getId(), HR1).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("hr@example.test"));
        mvc.perform(get(path, company.getId(), HR2).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isNotFound());
        mvc.perform(get(path, other.getId(), HR1).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isNotFound());
    }

    private static IdentityUserStatus account(UUID id, String email, String status, Role role, UUID companyId) {
        return new ObjectMapper().convertValue(Map.of("userId", id, "email", email, "fullName", "Người phỏng vấn",
            "status", status, "role", role, "companyId", companyId, "companyLocked", false), IdentityUserStatus.class);
    }
}
