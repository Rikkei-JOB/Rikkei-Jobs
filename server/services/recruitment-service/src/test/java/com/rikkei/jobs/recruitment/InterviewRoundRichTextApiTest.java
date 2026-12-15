package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Ghi chú vòng phỏng vấn: lọc HTML, đếm theo văn bản thuần, trần thô 50.000 (mentor và HR). */
class InterviewRoundRichTextApiTest extends InterviewIntegrationSupport {
    private static final String TOO_LONG = "Ghi chú vòng phỏng vấn quá dài.";

    private String mentorBearer() {
        UUID mentor = UUID.randomUUID();
        when(mentors.email(mentor)).thenReturn("hr@test.local");
        return token(mentor, Role.MENTOR, null);
    }

    private String body(String result, String note, String reason) throws Exception {
        var map = new LinkedHashMap<String, Object>();
        map.put("result", result);
        if (note != null) map.put("note", note);
        if (reason != null) map.put("reason", reason);
        return json.writeValueAsString(map);
    }

    private ResultActions hrPut(String result, String note, String reason) throws Exception {
        return mvc.perform(put("/recruitment/applications/{a}/rounds/{r}", applicationId, roundId)
            .header("Authorization", hr()).contentType("application/json").content(body(result, note, reason)));
    }

    private ResultActions mentorPut(String result, String note, String reason) throws Exception {
        return mvc.perform(put("/recruitment/mentor/rounds/{r}", roundId)
            .header("Authorization", mentorBearer()).contentType("application/json").content(body(result, note, reason)));
    }

    private interface Sender { ResultActions send(String result, String note, String reason) throws Exception; }

    private void forBothPaths(Check check) throws Exception {
        check.run(this::hrPut);
        // Đặt lại dữ liệu để lượt mentor chạy trên vòng sạch.
        jdbc.update("delete from recruitment.interview_round_revisions");
        jdbc.update("update recruitment.interview_rounds set result='PENDING', note=null where id=?", roundId);
        check.run(this::mentorPut);
    }

    private interface Check { void run(Sender sender) throws Exception; }

    private String storedNote() {
        return jdbc.queryForObject("select note from recruitment.interview_rounds where id=?", String.class, roundId);
    }

    @Test void stripsScriptAndHandlersAndStoresFilteredRevision() throws Exception {
        forBothPaths(sender -> {
            sender.send("PENDING", "<p onclick=\"x()\">Tốt</p><script>alert(1)</script>", null).andExpect(status().isOk());
            String note = storedNote();
            assertThat(note).contains("Tốt").doesNotContain("<script").doesNotContain("alert").doesNotContain("onclick");
            String newNote = jdbc.queryForObject(
                "select new_note from recruitment.interview_round_revisions where round_id=? order by created_at desc limit 1",
                String.class, roundId);
            assertThat(newNote).isEqualTo(note);
        });
    }

    @Test void keepsLegacyPlainTextIntact() throws Exception {
        forBothPaths(sender -> {
            sender.send("PENDING", "Ứng viên trả lời tốt & rõ ràng <3", null).andExpect(status().isOk());
            assertThat(storedNote()).isEqualTo("Ứng viên trả lời tốt & rõ ràng <3");
        });
    }

    @Test void emptyParagraphBecomesNull() throws Exception {
        forBothPaths(sender -> {
            sender.send("PENDING", "<p>&nbsp;</p>", null).andExpect(status().isOk());
            assertThat(storedNote()).isNull();
        });
    }

    @Test void noShowWithEmptyParagraphIsRejected() throws Exception {
        forBothPaths(sender -> sender.send("NO_SHOW", "<p>&nbsp;</p>", "Không đến").andExpect(status().isBadRequest()));
    }

    @Test void acceptsExactly2000PlainCharsInsideStrong() throws Exception {
        forBothPaths(sender -> {
            sender.send("PENDING", "<p><strong>" + "a".repeat(2000) + "</strong></p>", null).andExpect(status().isOk());
            assertThat(storedNote()).contains("a".repeat(2000));
        });
    }

    @Test void rejects2001PlainChars() throws Exception {
        forBothPaths(sender -> sender.send("PENDING", "<p><strong>" + "a".repeat(2001) + "</strong></p>", null)
            .andExpect(status().isBadRequest()));
    }

    @Test void rejectsRawLongerThanLimit() throws Exception {
        forBothPaths(sender -> sender.send("PENDING", "a".repeat(50_001), null).andExpect(status().isBadRequest()));
    }

    @Test void rejectsTooLongMessageForPlainTextOver2000() throws Exception {
        forBothPaths(sender -> sender.send("PENDING", "a".repeat(2001), null).andExpect(status().isBadRequest())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value(TOO_LONG)));
    }

    @Test void resendingSameFilteredNoteOnPassedRoundNeedsNoReason() throws Exception {
        pick(propose(3600)).andExpect(status().isOk());
        when(clock.instant()).thenReturn(NOW.plusSeconds(5400));
        hrPut("PASS", "<p>Tốt</p>", null).andExpect(status().isOk());
        long before = count("interview_round_revisions");
        // Bản gửi lại có thẻ độc, nhưng sau lọc trùng ghi chú đã lưu nên không phải "sửa".
        hrPut("PASS", "<p>Tốt</p><script>x()</script>", null).andExpect(status().isOk());
        mentorPut("PASS", "<p>Tốt</p><script>x()</script>", null).andExpect(status().isOk());
        assertThat(count("interview_round_revisions")).isEqualTo(before);
    }
}
