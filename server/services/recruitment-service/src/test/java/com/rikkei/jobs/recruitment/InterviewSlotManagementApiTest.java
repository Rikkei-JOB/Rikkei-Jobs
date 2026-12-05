package com.rikkei.jobs.recruitment;

import java.sql.Timestamp;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InterviewSlotManagementApiTest extends InterviewIntegrationSupport {
    private Map<String,Object> slot(UUID id,long offset,long duration) {
        var data=new HashMap<String,Object>();data.put("id",id);data.put("startAt",NOW.plusSeconds(offset).toString());data.put("endAt",NOW.plusSeconds(offset+duration).toString());return data;
    }
    private Map<String,Object> request(List<Map<String,Object>> slots) {
        var data=new HashMap<String,Object>();data.put("mutationId",UUID.randomUUID());
        String token=jdbc.queryForObject("select to_jsonb(r)->>'slot_mutation_id' from recruitment.interview_rounds r where id=?",String.class,roundId);
        data.put("expectedMutationId",token==null?null:UUID.fromString(token));
        data.put("slots",slots);return data;
    }
    private org.springframework.test.web.servlet.ResultActions save(Map<String,Object> data) throws Exception {
        return mvc.perform(put("/recruitment/rounds/{r}/slots",roundId).header("Authorization",hr()).contentType("application/json").content(json.writeValueAsString(data)));
    }
    @Test void editsPreserveUntouchedIdsAndOriginalTimesWhileRecordingHistory() throws Exception {
        UUID kept=propose(3600,7200);
        UUID edited=jdbc.queryForObject("select id from recruitment.interview_slots where round_id=? and start_at=?",UUID.class,roundId,Timestamp.from(NOW.plusSeconds(7200)));
        save(request(List.of(slot(kept,3600,1800),slot(edited,10800,3600),slot(null,18000,1800))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.slots.length()").value(3));
        assertThat(jdbc.queryForObject("select status from recruitment.interview_slots where id=?",String.class,kept)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("select status from recruitment.interview_slots where id=?",String.class,edited)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select start_at from recruitment.interview_slots where id=?",Timestamp.class,edited).toInstant()).isEqualTo(NOW.plusSeconds(7200));
        assertThat(jdbc.queryForObject("select replaced_by from recruitment.interview_slots where id=?",UUID.class,edited)).isNotNull();
        assertThat(jdbc.queryForObject("select cancelled_by from recruitment.interview_slots where id=?",UUID.class,edited)).isNotNull();
        pick(edited).andExpect(status().isConflict());pick(kept).andExpect(status().isOk());
    }
    @Test void staleWritesAreRejectedAndRetriesDoNotCreateDuplicates() throws Exception {
        UUID first=propose(3600);var stale=request(List.of(slot(first,7200,1800)));
        var data=request(List.of(slot(first,10800,1800)));
        save(data).andExpect(status().isOk());int count=count("interview_slots"),notices=count("interview_notification_outbox");
        save(data).andExpect(status().isOk());assertThat(count("interview_slots")).isEqualTo(count);assertThat(count("interview_notification_outbox")).isEqualTo(notices);
        save(stale).andExpect(status().isConflict());assertThat(count("interview_slots")).isEqualTo(count);
    }
    @Test void removingLastSlotRequiresConfirmationAndPreservesTheCancelledRow() throws Exception {
        UUID first=propose(3600);var data=request(List.of());
        save(data).andExpect(status().isBadRequest());data.put("confirmEmpty",true);save(data).andExpect(status().isOk());
        assertThat(count("interview_slots")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from recruitment.interview_slots where id=?",String.class,first)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select count(*) from recruitment.interview_notification_outbox where type='PROPOSAL_UPDATED' and status='PENDING'",Integer.class)).isEqualTo(1);
        pick(first).andExpect(status().isConflict());
    }
    @Test void pickedScheduleCannotBeOverwrittenByAnOldDraft() throws Exception {
        UUID first=propose(3600);var data=request(List.of(slot(first,7200,1800)));
        pick(first).andExpect(status().isOk());save(data).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select status from recruitment.interview_schedules",String.class)).isEqualTo("SCHEDULED");
    }
    @Test void confirmedReschedulingNeedsReasonAndMatchingScheduleAndCannotChangeAnOngoingInterview() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());var data=request(List.of(slot(null,10800,1800)));
        data.put("expectedScheduleId",jdbc.queryForObject("select id from recruitment.interview_schedules",UUID.class));
        save(data).andExpect(status().isBadRequest());data.put("reason","Người phỏng vấn đổi lịch");
        save(data).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select cancel_reason from recruitment.interview_schedules",String.class)).isEqualTo("Người phỏng vấn đổi lịch");
        UUID next=jdbc.queryForObject("select id from recruitment.interview_slots where status='OPEN'",UUID.class);pick(next).andExpect(status().isOk());
        var ongoing=request(List.of(slot(null,18000,1800)));ongoing.put("expectedScheduleId",jdbc.queryForObject("select id from recruitment.interview_schedules where status='SCHEDULED'",UUID.class));ongoing.put("reason","Đổi lần nữa");
        org.mockito.Mockito.when(clock.instant()).thenReturn(NOW.plusSeconds(10800));save(ongoing).andExpect(status().isConflict());
    }
    @Test void invalidBatchDoesNotCancelAnythingAndForeignOrHistoricalIdsCannotBeEdited() throws Exception {
        UUID first=propose(3600);
        save(request(List.of(slot(first,3600,1800),slot(null,3700,1800)))).andExpect(status().isBadRequest());
        save(request(List.of(slot(UUID.randomUUID(),7200,1800)))).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select status from recruitment.interview_slots where id=?",String.class,first)).isEqualTo("OPEN");
        var data=request(List.of(slot(first,7200,1800)));save(data).andExpect(status().isOk());
        save(request(List.of(slot(first,10800,1800)))).andExpect(status().isConflict());
    }
    @Test void legacyRescheduleCannotBypassConfirmedScheduleReason() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        mvc.perform(post("/recruitment/rounds/{r}/reschedule",roundId).header("Authorization",hr()).contentType("application/json").content(slots(7200)))
            .andExpect(status().isConflict());
    }
    @Test void dependencyFailureRollsBackSlotReplacementAndCancellationMetadata() throws Exception {
        UUID first=propose(3600);var data=request(List.of(slot(first,7200,1800)));
        org.mockito.Mockito.when(identities.get(org.mockito.ArgumentMatchers.any())).thenThrow(
            new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503,"IDENTITY_UNAVAILABLE","Identity unavailable"));
        save(data).andExpect(status().isServiceUnavailable());
        assertThat(count("interview_slots")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from recruitment.interview_slots where id=?",String.class,first)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("select replaced_by from recruitment.interview_slots where id=?",UUID.class,first)).isNull();
        assertThat(jdbc.queryForObject("select slot_mutation_id from recruitment.interview_rounds where id=?",UUID.class,roundId)).isEqualTo(data.get("expectedMutationId"));
    }
    @Test void onlyCompanyHrCanManageSlots() throws Exception {
        propose(3600);var data=request(List.of(slot(null,7200,1800)));
        String body=json.writeValueAsString(data);
        mvc.perform(put("/recruitment/rounds/{r}/slots",roundId).header("Authorization",token(UUID.randomUUID(),com.rikkei.jobs.common.config.security.principle.Role.HR,UUID.randomUUID()))
            .contentType("application/json").content(body)).andExpect(status().isNotFound());
        mvc.perform(put("/recruitment/rounds/{r}/slots",roundId).header("Authorization",token(UUID.randomUUID(),com.rikkei.jobs.common.config.security.principle.Role.STAFF,null))
            .contentType("application/json").content(body)).andExpect(status().isForbidden());
    }
}
