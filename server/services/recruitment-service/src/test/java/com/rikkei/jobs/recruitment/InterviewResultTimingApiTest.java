package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InterviewResultTimingApiTest extends InterviewIntegrationSupport {
    private org.springframework.test.web.servlet.ResultActions result(String value) throws Exception {
        return mvc.perform(put("/recruitment/applications/{a}/rounds/{r}", applicationId, roundId)
            .header("Authorization", hr()).contentType("application/json")
            .content("{\"result\":\"" + value + "\",\"note\":\"Nhận xét\",\"reason\":\"Hiệu chỉnh đánh giá\"}"));
    }

    @Test void blocksBeforeEndWithoutChangingResultAuditOrSchedule() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        when(clock.instant()).thenReturn(NOW.plusSeconds(5399));
        result("PASS").andExpect(status().isConflict());
        result("FAIL").andExpect(status().isConflict());
        assertThat(count("interview_round_revisions")).isZero();
        assertThat(jdbc.queryForObject("select result from recruitment.interview_rounds where id=?", String.class, roundId)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select status from recruitment.interview_schedules where round_id=?", String.class, roundId)).isEqualTo("SCHEDULED");
    }

    @Test void allowsExactlyAtEndAndLaterRevisionAfterDone() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        when(clock.instant()).thenReturn(NOW.plusSeconds(5400));
        result("PASS").andExpect(status().isOk());
        when(clock.instant()).thenReturn(NOW.plusSeconds(5401));
        result("FAIL").andExpect(status().isOk());
        assertThat(count("interview_round_revisions")).isEqualTo(2);
    }

    @Test void rejectsMissingScheduleEvenWithLegacyStartTime() throws Exception {
        jdbc.update("update recruitment.interview_rounds set scheduled_at=? where id=?", java.sql.Timestamp.from(NOW.minusSeconds(7200)), roundId);
        result("PASS").andExpect(status().isConflict());
    }

    @Test void openProposalAloneDoesNotAllowResults() throws Exception {
        propose(3600);
        when(clock.instant()).thenReturn(NOW.plusSeconds(7200));
        result("PASS").andExpect(status().isConflict());
    }

    @Test void oldElapsedScheduleCannotUnlockNewConfirmedSchedule() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        manageProposal(10800).andExpect(status().isOk());
        UUID newSlot = jdbc.queryForObject("select id from recruitment.interview_slots where round_id=? and status='OPEN'", UUID.class, roundId);
        pick(newSlot).andExpect(status().isOk());
        when(clock.instant()).thenReturn(NOW.plusSeconds(7200));
        result("PASS").andExpect(status().isConflict());
        when(clock.instant()).thenReturn(NOW.plusSeconds(12600));
        result("PASS").andExpect(status().isOk());
    }

    @Test void rejectsCancelledScheduleEvenAfterItsEnd() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        jdbc.update("update recruitment.interview_schedules set status='CANCELLED' where round_id=?", roundId);
        when(clock.instant()).thenReturn(NOW.plusSeconds(7200));
        result("PASS").andExpect(status().isConflict());
    }

    @Test void doneFlagDoesNotBypassEndTime() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        jdbc.update("update recruitment.interview_schedules set status='DONE' where round_id=?", roundId);
        result("PASS").andExpect(status().isConflict());
    }

    @Test void pendingNotesRemainEditableWithoutCompletingSchedule() throws Exception {
        result("PENDING").andExpect(status().isOk());
        pick(propose(3600)).andExpect(status().isOk());
        result("PENDING").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select status from recruitment.interview_schedules where round_id=?", String.class, roundId)).isEqualTo("SCHEDULED");
    }

    @Test void mentorGetsEndTimeAndUsesTheSameBoundary() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        UUID mentor = UUID.randomUUID();
        when(mentors.email(mentor)).thenReturn("hr@test.local");
        String bearer = token(mentor, Role.MENTOR, null);
        mvc.perform(get("/recruitment/mentor/rounds").header("Authorization", bearer))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].round.schedule.endAt").value(NOW.plusSeconds(5400).toString()));
        mvc.perform(put("/recruitment/mentor/rounds/{r}", roundId).header("Authorization", bearer)
            .contentType("application/json").content("{\"result\":\"PASS\"}"))
            .andExpect(status().isConflict());
        when(clock.instant()).thenReturn(NOW.plusSeconds(5400));
        mvc.perform(put("/recruitment/mentor/rounds/{r}", roundId).header("Authorization", bearer)
            .contentType("application/json").content("{\"result\":\"PASS\"}"))
            .andExpect(status().isOk());
    }
}
