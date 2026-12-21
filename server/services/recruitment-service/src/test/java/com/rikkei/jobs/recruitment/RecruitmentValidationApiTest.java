package com.rikkei.jobs.recruitment;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RecruitmentValidationApiTest extends InterviewIntegrationSupport {
    @org.springframework.beans.factory.annotation.Autowired com.rikkei.jobs.recruitment.service.OfferExpiryJob expiry;
    private org.springframework.test.web.servlet.ResultActions result(String value, String note, String reason) throws Exception {
        var body = new java.util.HashMap<String, Object>();
        body.put("result", value); body.put("note", note); body.put("reason", reason);
        return mvc.perform(put("/recruitment/applications/{a}/rounds/{r}", applicationId, roundId)
            .header("Authorization", hr()).contentType("application/json").content(json.writeValueAsString(body)));
    }
    private void ready() throws Exception {
        confirmEndedInterview(roundId);
        result("PASS", "Đạt", null).andExpect(status().isOk());
    }
    private String terms(String start, String deadline) throws Exception {
        return json.writeValueAsString(Map.of("position", "Java Developer", "salary", 12000000,
            "startDate", start, "branchId", branch, "responseDeadline", deadline));
    }
    private org.springframework.test.web.servlet.ResultActions send(String start, String deadline) throws Exception {
        return mvc.perform(post("/recruitment/applications/{a}/offer", applicationId).header("Authorization", hr())
            .contentType("application/json").content(terms(start, deadline)));
    }
    private UUID send() throws Exception {
        return UUID.fromString(json.readTree(send("2030-02-01", "2030-01-03T00:00:00Z")
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asText());
    }
    private org.springframework.test.web.servlet.ResultActions revoke(UUID offer, String reason, String bearer) throws Exception {
        return mvc.perform(post("/recruitment/applications/{a}/offer/revoke", applicationId).header("Authorization", bearer)
            .contentType("application/json").content(json.writeValueAsString(Map.of("offerId", offer, "reason", reason))));
    }

    @Test void correctionsAndResetsRequireIndependentAuditedReason() throws Exception {
        ready();
        result("FAIL", "Nhận xét mới", null).andExpect(status().isBadRequest());
        result("PENDING", "Đạt", " ").andExpect(status().isBadRequest());
        result("PASS", "Sửa ghi chú", null).andExpect(status().isBadRequest());
        assertThat(count("interview_round_revisions")).isEqualTo(1);
        result("PENDING", "Đạt", "Cần phỏng vấn bổ sung").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select reason from recruitment.interview_round_revisions where old_result='PASS'", String.class)).isEqualTo("Cần phỏng vấn bổ sung");
        assertThat(jdbc.queryForObject("select status from recruitment.interview_schedules", String.class)).isEqualTo("DONE");
    }

    @Test void noShowRequiresCommentAndCannotQualifyForOffer() throws Exception {
        confirmEndedInterview(roundId);
        result("NO_SHOW", " ", null).andExpect(status().isBadRequest());
        result("NO_SHOW", "Ứng viên không tham dự", null).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("NO_SHOW"));
        send("2030-02-01", "2030-01-03T00:00:00Z").andExpect(status().isConflict());
    }

    @Test void legacyPassedResultWithoutConfirmedElapsedScheduleCannotSendOffer() throws Exception {
        jdbc.update("update recruitment.interview_rounds set result='PASS' where id=?", roundId);
        send("2030-02-01", "2030-01-03T00:00:00Z").andExpect(status().isConflict());
        assertThat(count("offers")).isZero();
    }

    @Test void sendingRechecksCancelledAndFutureSchedules() throws Exception {
        ready();
        jdbc.update("update recruitment.interview_schedules set status='CANCELLED'");
        send("2030-02-01", "2030-01-03T00:00:00Z").andExpect(status().isConflict());
        jdbc.update("update recruitment.interview_schedules set status='DONE'");
        jdbc.update("update recruitment.interview_slots set end_at=?", java.sql.Timestamp.from(NOW.plusSeconds(3600)));
        send("2030-02-01", "2030-01-03T00:00:00Z").andExpect(status().isConflict());
    }

    @Test void offerDatesUseVietnamMidnightAndRejectPastStart() throws Exception {
        ready();
        send("2029-12-31", "2030-01-03T00:00:00Z").andExpect(status().isBadRequest());
        send("2030-01-03", "2030-01-02T17:00:00Z").andExpect(status().isBadRequest());
        send("2030-01-03", "2030-01-02T16:59:59Z").andExpect(status().isCreated());
    }

    @Test void onboardIsBlockedUntilVietnamStartDateAndRemainsIdempotent() throws Exception {
        ready(); UUID offer = send();
        when(identities.getBatch(anyList())).thenReturn(Map.of(user, new com.rikkei.jobs.recruitment.client.CandidateIdentity(user, "Candidate", null)));
        mvc.perform(post("/recruitment/me/offers/{id}/accept", offer).header("Authorization", candidate())).andExpect(status().isOk());
        mvc.perform(get("/recruitment/me/applications/{id}", applicationId).header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("HIRED"))
            .andExpect(jsonPath("$.onboardConfirmedAt").value(nullValue()));
        mvc.perform(get("/recruitment/hr/applications").param("onboarding", "PENDING").param("q", "candidate").header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].onboardConfirmedAt").value(nullValue()));
        mvc.perform(get("/recruitment/hr/applications").param("onboarding", "CONFIRMED").header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        when(clock.instant()).thenReturn(Instant.parse("2030-01-31T16:59:59Z"));
        mvc.perform(post("/recruitment/applications/{a}/offer/confirm-onboard", applicationId).header("Authorization", hr())).andExpect(status().isConflict());
        mvc.perform(get("/recruitment/me/notifications").header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.type == 'ONBOARDING_CONFIRMED')]").isEmpty());
        when(clock.instant()).thenReturn(Instant.parse("2030-01-31T17:00:00Z"));
        mvc.perform(post("/recruitment/applications/{a}/offer/confirm-onboard", applicationId).header("Authorization", hr())).andExpect(status().isOk());
        when(clock.instant()).thenReturn(Instant.parse("2030-02-02T00:00:00Z"));
        mvc.perform(post("/recruitment/applications/{a}/offer/confirm-onboard", applicationId).header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.confirmedAt").value("2030-01-31T17:00:00Z"));
        mvc.perform(get("/recruitment/me/applications/{id}", applicationId).header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.onboardConfirmedAt").value("2030-01-31T17:00:00Z"));
        mvc.perform(get("/recruitment/me/applications").header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].onboardConfirmedAt").value("2030-01-31T17:00:00Z"));
        mvc.perform(get("/recruitment/hr/applications").param("onboarding", "CONFIRMED").param("q", "candidate").header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].onboardConfirmedAt").value("2030-01-31T17:00:00Z"));
        mvc.perform(get("/recruitment/hr/applications").param("onboarding", "PENDING").header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/recruitment/me/notifications").header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.type == 'ONBOARDING_CONFIRMED')].href")
                .value(org.hamcrest.Matchers.contains("/candidate/applications/" + applicationId)));
        mvc.perform(get("/recruitment/me/notifications").header("Authorization",
            token(UUID.randomUUID(), com.rikkei.jobs.common.config.security.principle.Role.CANDIDATE, null)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        assertThat(count("employment_records")).isEqualTo(1);
    }

    @Test void revokeAndReissuePreserveBothVersionsAndBlockOldActions() throws Exception {
        ready(); UUID old = send();
        revoke(old, " ", hr()).andExpect(status().isBadRequest());
        revoke(old, "Cập nhật điều khoản", token(UUID.randomUUID(), com.rikkei.jobs.common.config.security.principle.Role.HR, UUID.randomUUID()))
            .andExpect(status().isNotFound());
        revoke(old, "Cập nhật điều khoản", hr()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"));
        assertThat(jdbc.queryForObject("select status from recruitment.applications where id=?", String.class, applicationId)).isEqualTo("INTERVIEW");
        UUID current = send(); assertThat(current).isNotEqualTo(old);
        mvc.perform(post("/recruitment/me/offers/{id}/accept", old).header("Authorization", candidate())).andExpect(status().isConflict());
        revoke(old, "Lặp thao tác cũ", hr()).andExpect(status().isConflict());
        assertThat(count("offers")).isEqualTo(2);
        mvc.perform(get("/recruitment/me/offers/{id}", old).header("Authorization", candidate()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.revokeReason").value("Cập nhật điều khoản"));
        mvc.perform(get("/recruitment/applications/{a}", applicationId).header("Authorization", hr()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.offer.id").value(current.toString()))
            .andExpect(jsonPath("$.offerHistory.length()").value(2));
        mvc.perform(post("/recruitment/me/offers/{id}/accept", current).header("Authorization", candidate())).andExpect(status().isOk());
        revoke(current, "Không cho thu hồi offer đã nhận", hr()).andExpect(status().isConflict());
    }



    @Test void revokeAndAcceptSerializeWithExactlyOneWinner() throws Exception {
        ready(); UUID offer = send();
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var first = executor.submit(() -> { start.await(); return revoke(offer, "Điều chỉnh offer", hr()).andReturn().getResponse().getStatus(); });
            var second = executor.submit(() -> { start.await(); return mvc.perform(post("/recruitment/me/offers/{id}/accept", offer).header("Authorization", candidate())).andReturn().getResponse().getStatus(); });
            start.countDown();
            assertThat(java.util.List.of(first.get(10, java.util.concurrent.TimeUnit.SECONDS), second.get(10, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
            String status = jdbc.queryForObject("select status from recruitment.offers where id=?", String.class, offer);
            assertThat(count("employment_records")).isEqualTo("ACCEPTED".equals(status) ? 1 : 0);
        } finally { executor.shutdownNow(); }
    }

    @Test void reissuePreservesFullReasonAndExpiryOnlyProcessesCurrentVersion() throws Exception {
        ready(); UUID old = send();
        revoke(old, "x".repeat(1000), hr()).andExpect(status().isOk());
        UUID current = send();
        assertThat(jdbc.queryForObject("select version from recruitment.offers where id=?", Integer.class, current)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(distinct sent_history_id) from recruitment.offers", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select href from recruitment.candidate_notifications where type='OFFER' order by created_at desc,id desc limit 1", String.class))
            .isIn("/candidate/offers/" + old, "/candidate/offers/" + current);
        assertThat(jdbc.queryForObject("select count(*) from recruitment.candidate_notifications where type='OFFER' and href=?", Integer.class, "/candidate/offers/" + current)).isEqualTo(1);
        when(clock.instant()).thenReturn(Instant.parse("2030-01-03T00:00:00Z"));
        assertThat(expiry.expireDue()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from recruitment.offers where id=?", String.class, old)).isEqualTo("REVOKED");
        assertThat(jdbc.queryForObject("select status from recruitment.offers where id=?", String.class, current)).isEqualTo("EXPIRED");
    }

    @Test void expiredOfferCannotBeRevokedAndGenericTransitionCannotBypassRevoke() throws Exception {
        ready(); UUID offer = send();
        mvc.perform(post("/recruitment/applications/{a}/transition", applicationId).header("Authorization", hr())
            .contentType("application/json").content("{\"toStatus\":\"INTERVIEW\"}")).andExpect(status().isConflict());
        when(clock.instant()).thenReturn(Instant.parse("2030-01-03T00:00:00Z"));
        revoke(offer, "Thu hồi muộn", hr()).andExpect(status().isConflict());
    }
}
