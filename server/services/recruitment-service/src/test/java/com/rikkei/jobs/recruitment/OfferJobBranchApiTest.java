package com.rikkei.jobs.recruitment;

import java.util.List;
import java.util.UUID;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferBranches;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferBranches.Branch;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.request.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.service.*;
import com.rikkei.jobs.common.config.security.principle.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class OfferJobBranchApiTest extends ApplicationIntegrationSupport {
    @Autowired ApplicationTransitionService transitions;
    @Autowired InterviewRoundService rounds;

    UUID eligible() throws Exception {
        var id = apply();
        var actor = new AuthPrincipal(UUID.randomUUID(), Role.HR, company);
        transitions.transition(id, ApplicationStatus.SCREENING, actor.getUserId(), null);
        transitions.transition(id, ApplicationStatus.INTERVIEW, actor.getUserId(), null);
        var round = rounds.create(actor, id, new CreateRoundRequest("Final", interviewerId("hr@example.test"), null));
        confirmEndedInterview(round.id());
        rounds.update(actor, id, round.id(), new UpdateRoundRequest(InterviewRoundResult.PASS, null));
        return id;
    }
    private String auth() {
        return token(user, Role.HR, company);
    }

    private String bodyOffer(UUID selected, String extra) {
        var selection = selected == null ? "" : ",\"branchId\":\"" + selected + "\"";
        return "{\"position\":\"Java\",\"salary\":12000000,\"startDate\":\"2030-02-01\","
            + "\"responseDeadline\":\"2030-01-03T00:00:00Z\"" + selection + extra + "}";
    }

    private org.springframework.test.web.servlet.ResultActions send(UUID id, UUID selected, String extra) throws Exception {
        return mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", auth())
            .contentType("application/json").content(bodyOffer(selected, extra)));
    }

    private org.springframework.test.web.servlet.ResultActions options(UUID id, String bearer) throws Exception {
        return mvc.perform(get("/recruitment/applications/{id}/offer-location", id).header("Authorization", bearer));
    }

    @Test void persistsSelectedBranchAndIgnoresClientAddress() throws Exception {
        var id = eligible();
        var daNang = new Branch(UUID.randomUUID(), "Đà Nẵng", "456 Đường mới", "DA_NANG", "Đà Nẵng");
        var main = new Branch(branch, "Trụ sở", "123 Đường mới", "HA_NOI", "Hà Nội");
        when(locations.getBranches(job, company)).thenReturn(new JobOfferBranches(job, company, branch, List.of(main, daNang)));
        options(id, auth()).andExpect(status().isOk()).andExpect(jsonPath("$.defaultBranchId").value(branch.toString()))
            .andExpect(jsonPath("$.branches.length()").value(2));
        send(id, daNang.id(), ",\"workLocation\":\"FAKE\"").andExpect(status().isCreated())
            .andExpect(jsonPath("$.workLocation").value("Đà Nẵng — 456 Đường mới, Đà Nẵng"));
        assertEquals("Đà Nẵng — 456 Đường mới, Đà Nẵng",
            jdbc.queryForObject("select work_location from recruitment.offers where application_id=?", String.class, id));
    }

    @Test void rejectsMissingBranchId() throws Exception {
        var id = eligible();
        send(id, null, ",\"workLocation\":\"FAKE\"").andExpect(status().isBadRequest());
        assertEquals(0, count("offers"));
    }

    @Test void rejectsIneligibleBranchAtSendTimeWithoutMutation() throws Exception {
        var id = eligible();
        options(id, auth()).andExpect(status().isOk()).andExpect(jsonPath("$.branches[0].id").value(branch.toString()));
        when(locations.getBranches(job, company)).thenReturn(new JobOfferBranches(job, company, null, List.of()));
        send(id, branch, "").andExpect(status().isConflict());
        assertEquals(0, count("offers"));
        assertEquals("INTERVIEW", jdbc.queryForObject("select status from recruitment.applications where id=?", String.class, id));
    }

    @Test void storesLongBranchAddressWithoutTruncating() throws Exception {
        var id = eligible();
        var address = new Branch(branch, "N".repeat(255), "A".repeat(255), "HA_NOI", "C".repeat(100));
        when(locations.getBranches(job, company)).thenReturn(new JobOfferBranches(job, company, branch, List.of(address)));
        send(id, branch, "").andExpect(status().isCreated());
        assertEquals(615, jdbc.queryForObject("select length(work_location) from recruitment.offers where application_id=?", Integer.class, id));
    }

    @Test void previewRequiresOwnCompanyAndReportsMissingBranches() throws Exception {
        var id = eligible();
        when(locations.getBranches(job, company)).thenReturn(new JobOfferBranches(job, company, null, List.of()));
        options(id, auth()).andExpect(status().isOk()).andExpect(jsonPath("$.blockedReason").isNotEmpty())
            .andExpect(jsonPath("$.branches").isEmpty());
        clearInvocations(locations);
        options(id, token(user, Role.HR, UUID.randomUUID())).andExpect(status().isNotFound());
        verifyNoInteractions(locations);
    }

    @Test void resendStoresFreshLocationWithoutChangingHistory() throws Exception {
        var id = eligible();
        var first = send(id, branch, "").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var oldId = json.readTree(first).get("id").asText();
        mvc.perform(post("/recruitment/applications/{id}/offer/revoke", id).header("Authorization", auth())
            .contentType("application/json").content("{\"offerId\":\"" + oldId + "\",\"reason\":\"Cập nhật chi nhánh\"}"))
            .andExpect(status().isOk());
        var daNang = new Branch(UUID.randomUUID(), "Đà Nẵng", "456 Đường mới", "DA_NANG", "Đà Nẵng");
        when(locations.getBranches(job, company)).thenReturn(new JobOfferBranches(job, company, null, List.of(daNang)));
        send(id, branch, "").andExpect(status().isConflict());
        assertEquals(1, count("offers"));
        send(id, daNang.id(), "").andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(2))
            .andExpect(jsonPath("$.workLocation").value("Đà Nẵng — 456 Đường mới, Đà Nẵng"));
        when(locations.getBranches(job, company)).thenThrow(new RecruitmentDependencyException(503, "DEPENDENCY_UNAVAILABLE", "Timeout"));
        mvc.perform(get("/recruitment/me/offers/{id}", oldId).header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.workLocation").value("Trụ sở — 123 Đường mới, Hà Nội"));
    }

    @Test void rejectsMalformedUpstreamAndDependencyFailureWithoutWriting() throws Exception {
        var id = eligible();
        var main = new Branch(branch, "Trụ sở", "123 Đường mới", "HA_NOI", "Hà Nội");
        for (var value : new JobOfferBranches[]{
            null,
            new JobOfferBranches(job, UUID.randomUUID(), branch, List.of(main)),
            new JobOfferBranches(UUID.randomUUID(), company, branch, List.of(main)),
            new JobOfferBranches(job, company, UUID.randomUUID(), List.of(main)),
            new JobOfferBranches(job, company, branch, List.of(new Branch(branch, " ", "Địa chỉ", "HA_NOI", "Hà Nội")))}) {
            when(locations.getBranches(job, company)).thenReturn(value);
            send(id, branch, "").andExpect(status().isBadGateway());
        }
        when(locations.getBranches(job, company)).thenThrow(new RecruitmentDependencyException(503, "DEPENDENCY_UNAVAILABLE", "Timeout"));
        send(id, branch, "").andExpect(status().isServiceUnavailable());
        options(id, auth()).andExpect(status().isServiceUnavailable());
        assertEquals(0, count("offers"));
    }
}
