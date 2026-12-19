package com.rikkei.jobs.recruitment;

import java.util.UUID;
import com.rikkei.jobs.recruitment.client.JobOfferLocationClient;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferLocation;
import com.rikkei.jobs.recruitment.dto.request.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.service.*;
import com.rikkei.jobs.common.config.security.principle.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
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
    JobOfferLocation location(String status) {
        return new JobOfferLocation(job, company, UUID.randomUUID(), "Trụ sở", "123 Đường mới", "Hà Nội", status);
    }
    String bodyOffer(String extra) {
        return "{\"position\":\"Java\",\"salary\":12000000,\"startDate\":\"2030-02-01\",\"responseDeadline\":\"2030-01-03T00:00:00Z\"" + extra + "}";
    }
    @Test void derivesSnapshotIgnoringClientAndKeepsOldSnapshot() throws Exception {
        var id = eligible();
        when(locations.getLocation(job, company)).thenReturn(location("ACTIVE"));
        mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", token(user, Role.HR, company))
            .contentType("application/json").content(bodyOffer(",\"workLocation\":\"FAKE\"")))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.workLocation").value("Trụ sở — 123 Đường mới, Hà Nội"));
        when(locations.getLocation(job, company)).thenReturn(location("INACTIVE"));
        assertEquals("Trụ sở — 123 Đường mới, Hà Nội", jdbc.queryForObject("select work_location from recruitment.offers where application_id=?", String.class, id));
    }
    @Test void acceptsMissingClientLocationAndLongBranchAddress() throws Exception {
        var id = eligible();
        when(locations.getLocation(job, company)).thenReturn(new JobOfferLocation(job, company, UUID.randomUUID(), "N".repeat(255), "A".repeat(255), "C".repeat(100), "ACTIVE"));
        mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", token(user, Role.HR, company))
            .contentType("application/json").content(bodyOffer(""))).andExpect(status().isCreated());
        assertEquals(615, jdbc.queryForObject("select length(work_location) from recruitment.offers where application_id=?", Integer.class, id));
    }
    @Test void blocksMissingInactiveAndMalformedLocationsAtomically() throws Exception {
        var id = eligible();
        for (var value : new JobOfferLocation[]{new JobOfferLocation(job, company, null, null, null, null, null), location("INACTIVE")}) {
            when(locations.getLocation(job, company)).thenReturn(value);
            mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", token(user, Role.HR, company))
                .contentType("application/json").content(bodyOffer(",\"workLocation\":\"FAKE\"")))
                .andExpect(status().isConflict());
        }
        when(locations.getLocation(job, company)).thenReturn(null);
        mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", token(user, Role.HR, company))
            .contentType("application/json").content(bodyOffer(""))).andExpect(status().isBadGateway());
        assertEquals(0, count("offers"));
        assertEquals("INTERVIEW", jdbc.queryForObject("select status from recruitment.applications where id=?", String.class, id));
    }
    @Test void previewRequiresOwnCompanyAndReportsMissingBranch() throws Exception {
        var id = eligible();
        when(locations.getLocation(job, company)).thenReturn(new JobOfferLocation(job, company, null, null, null, null, null));
        mvc.perform(get("/recruitment/applications/{id}/offer-location", id).header("Authorization", token(user, Role.HR, company)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.blockedReason").isNotEmpty());
        clearInvocations(locations);
        mvc.perform(get("/recruitment/applications/{id}/offer-location", id).header("Authorization", token(user, Role.HR, UUID.randomUUID())))
            .andExpect(status().isNotFound());
        verifyNoInteractions(locations);
    }

    @Test void reissueUsesCurrentBranchAndOldOfferSurvivesDependencyFailure() throws Exception {
        var id = eligible();
        var auth = token(user, Role.HR, company);
        var first = mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", auth)
            .contentType("application/json").content(bodyOffer(""))).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        var oldId = json.readTree(first).get("id").asText();
        mvc.perform(post("/recruitment/applications/{id}/offer/revoke", id).header("Authorization", auth)
            .contentType("application/json").content("{\"offerId\":\"" + oldId + "\",\"reason\":\"Cập nhật chi nhánh\"}"))
            .andExpect(status().isOk());
        when(locations.getLocation(job, company)).thenReturn(new JobOfferLocation(job, company, UUID.randomUUID(), "Đà Nẵng", "456 Đường mới", "Đà Nẵng", "ACTIVE"));
        mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", auth)
            .contentType("application/json").content(bodyOffer(""))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.version").value(2))
            .andExpect(jsonPath("$.workLocation").value("Đà Nẵng — 456 Đường mới, Đà Nẵng"));
        when(locations.getLocation(job, company)).thenThrow(new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503, "DEPENDENCY_UNAVAILABLE", "Unavailable"));
        mvc.perform(get("/recruitment/me/offers/{id}", oldId).header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.workLocation").value("Trụ sở — 123 Đường mới, Hà Nội"));
    }

    @Test void rejectsCrossCompanyAndMalformedUpstreamAndDependencyFailureWithoutWriting() throws Exception {
        var id = eligible();
        var auth = token(user, Role.HR, company);
        for (var value : new JobOfferLocation[]{
            new JobOfferLocation(job, UUID.randomUUID(), UUID.randomUUID(), "Branch", "Address", "City", "ACTIVE"),
            new JobOfferLocation(UUID.randomUUID(), company, UUID.randomUUID(), "Branch", "Address", "City", "ACTIVE"),
            new JobOfferLocation(job, company, UUID.randomUUID(), " ", "Address", "City", "ACTIVE"),
            new JobOfferLocation(job, company, UUID.randomUUID(), "Branch", "Address", "City", null)}) {
            when(locations.getLocation(job, company)).thenReturn(value);
            mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", auth)
                .contentType("application/json").content(bodyOffer(""))).andExpect(status().isBadGateway());
        }
        when(locations.getLocation(job, company)).thenThrow(new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503, "DEPENDENCY_UNAVAILABLE", "Timeout"));
        mvc.perform(post("/recruitment/applications/{id}/offer", id).header("Authorization", auth)
            .contentType("application/json").content(bodyOffer(""))).andExpect(status().isServiceUnavailable());
        assertEquals(0, count("offers"));
        assertEquals("INTERVIEW", jdbc.queryForObject("select status from recruitment.applications where id=?", String.class, id));
    }
}
