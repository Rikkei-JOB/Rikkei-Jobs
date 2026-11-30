package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: ứng viên xem lời mời và tự đặt mức "không" của mình. */
class CandidateInvitationApiTest extends ApplicationIntegrationSupport {

    private static final String LIST = "/recruitment/me/invitations";
    private static final String PREFS = "/recruitment/me/invitation-prefs";
    private static final String MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    private UUID saveInvitation(UUID owner, UUID companyId, String companyName, InvitationStatus status,
        LocalDate deadline, int daysAgo) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            insert into recruitment.job_invitations
              (id, job_id, user_id, company_id, company_name, job_title, job_level, job_deadline,
               message, match_score, status, invited_by, created_at)
            values (?,?,?,?,?,'Backend Developer Java','JUNIOR',?,?,78,?,?,?)
            """, id, UUID.randomUUID(), owner, companyId, companyName, deadline, MESSAGE,
            status.name(), UUID.randomUUID(), Timestamp.from(NOW.minus(daysAgo, ChronoUnit.DAYS)));
        return id;
    }

    private UUID saveInvitation(UUID owner) {
        return saveInvitation(owner, company, "Công ty A", InvitationStatus.SENT, LocalDate.of(2030, 6, 30), 1);
    }

    private ResultActions listMine() throws Exception {
        return mvc.perform(get(LIST).header("Authorization", candidate()));
    }

    private ResultActions decline(UUID id, boolean blockCompany) throws Exception {
        return mvc.perform(post(LIST + "/" + id + "/decline").header("Authorization", candidate())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"blockCompany\":" + blockCompany + "}"));
    }

    @Test
    void listsOwnInvitationsNewestFirst() throws Exception {
        saveInvitation(user, company, "Công ty A", InvitationStatus.SENT, LocalDate.of(2030, 6, 30), 5);
        saveInvitation(user, UUID.randomUUID(), "Công ty B", InvitationStatus.SENT, LocalDate.of(2030, 6, 30), 1);
        saveInvitation(UUID.randomUUID());

        listMine().andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[0].companyName").value("Công ty B"))
            .andExpect(jsonPath("$.items[1].companyName").value("Công ty A"))
            .andExpect(jsonPath("$.pendingCount").value(2))
            .andExpect(jsonPath("$.items[0].message").value(MESSAGE))
            .andExpect(jsonPath("$.items[0].matchScore").value(78));
    }

    @Test
    void expiredDerivedFromDeadline() throws Exception {
        // NOW là 2030-01-01 trong bộ test này.
        saveInvitation(user, company, "Hôm qua", InvitationStatus.SENT, LocalDate.of(2029, 12, 31), 2);
        saveInvitation(user, UUID.randomUUID(), "Hôm nay", InvitationStatus.SENT, LocalDate.of(2030, 1, 1), 1);

        listMine().andExpect(status().isOk())
            .andExpect(jsonPath("$.items[?(@.companyName=='Hôm qua')].expired").value(true))
            .andExpect(jsonPath("$.items[?(@.companyName=='Hôm nay')].expired").value(false));
    }

    @Test
    void applyHrefPointsAtTheJob() throws Exception {
        saveInvitation(user);

        listMine().andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].applyHref").value(org.hamcrest.Matchers.startsWith(
                "/candidate/applications/new?jobId=")));
    }

    @Test
    void neverNamesTheHr() throws Exception {
        saveInvitation(user);
        UUID invitedBy = jdbc.queryForObject(
            "select invited_by from recruitment.job_invitations", UUID.class);

        String body = listMine().andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(invitedBy.toString());
    }

    @Test
    void otherUsersInvitationIs404() throws Exception {
        UUID other = saveInvitation(UUID.randomUUID());

        decline(other, false).andExpect(status().isNotFound());
    }

    @Test
    void declineMarksDeclined() throws Exception {
        UUID id = saveInvitation(user);

        decline(id, false).andExpect(status().isNoContent());

        var row = jdbc.queryForMap("select status, responded_at from recruitment.job_invitations where id=?", id);
        assertThat(row.get("status")).isEqualTo("DECLINED");
        assertThat(row.get("responded_at")).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from recruitment.invitation_blocks", Long.class)).isZero();
    }

    @Test
    void declineWithBlockCompanyAddsBlock() throws Exception {
        UUID id = saveInvitation(user);

        decline(id, true).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
            "select count(*) from recruitment.invitation_blocks where user_id=? and company_id=?",
            Long.class, user, company)).isEqualTo(1);
    }

    @Test
    void declineTwiceIs409() throws Exception {
        UUID id = saveInvitation(user);
        decline(id, false).andExpect(status().isNoContent());

        decline(id, false).andExpect(status().isConflict());
    }

    @Test
    void declineAppliedIs409() throws Exception {
        UUID id = saveInvitation(user, company, "Công ty A", InvitationStatus.APPLIED,
            LocalDate.of(2030, 6, 30), 1);

        decline(id, false).andExpect(status().isConflict());
    }

    @Test
    void blockingTwiceIsIdempotent() throws Exception {
        UUID first = saveInvitation(user);
        UUID second = saveInvitation(user, company, "Công ty A", InvitationStatus.SENT,
            LocalDate.of(2030, 6, 30), 2);

        decline(first, true).andExpect(status().isNoContent());
        decline(second, true).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("select count(*) from recruitment.invitation_blocks", Long.class))
            .isEqualTo(1);
    }

    @Test
    void prefsRoundTrip() throws Exception {
        mvc.perform(put(PREFS).header("Authorization", candidate())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"pausedUntil\":\"2030-01-31T00:00:00Z\",\"levels\":[\"FRESHER\",\"JUNIOR\"]}"))
            .andExpect(status().isOk());

        mvc.perform(get(PREFS).header("Authorization", candidate()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.pausedUntil").value("2030-01-31T00:00:00Z"))
            .andExpect(jsonPath("$.levels.length()").value(2));
    }

    @Test
    void prefsReplaceLevelsInsteadOfAppending() throws Exception {
        mvc.perform(put(PREFS).header("Authorization", candidate()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"pausedUntil\":null,\"levels\":[\"FRESHER\",\"JUNIOR\"]}")).andExpect(status().isOk());

        mvc.perform(put(PREFS).header("Authorization", candidate()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"pausedUntil\":null,\"levels\":[\"SENIOR\"]}")).andExpect(status().isOk());

        mvc.perform(get(PREFS).header("Authorization", candidate()))
            .andExpect(jsonPath("$.levels.length()").value(1))
            .andExpect(jsonPath("$.levels[0]").value("SENIOR"));
    }

    /** Review Focus 5: thời điểm trong quá khứ không phải lỗi, chỉ là đã hết tạm nghỉ. */
    @Test
    void pastPausedUntilIsAccepted() throws Exception {
        mvc.perform(put(PREFS).header("Authorization", candidate()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pausedUntil\":\"2029-01-01T00:00:00Z\",\"levels\":[]}"))
            .andExpect(status().isOk());
    }

    /** Review Focus 5: tạm nghỉ không được dài hơn 90 ngày, nếu không nó thành nút tắt hẳn trá hình. */
    @Test
    void pauseOver90DaysIs400() throws Exception {
        mvc.perform(put(PREFS).header("Authorization", candidate()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pausedUntil\":\"2030-05-01T00:00:00Z\",\"levels\":[]}"))
            .andExpect(status().isBadRequest());
    }

    /**
     * Review #5: nút "90 ngày" của giao diện nằm đúng trên biên của máy chủ. Máy người dùng chạy nhanh hơn
     * máy chủ vài giây là đủ để nhận 400 mà họ không có cách nào sửa.
     */
    @Test
    void pauseExactlyAtMaxIsAccepted() throws Exception {
        String ninetyDays = NOW.plus(90, ChronoUnit.DAYS).plusSeconds(90).toString();

        mvc.perform(put(PREFS).header("Authorization", candidate()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pausedUntil\":\"" + ninetyDays + "\",\"levels\":[]}"))
            .andExpect(status().isOk());
    }

    @Test
    void unknownLevelIs400() throws Exception {
        mvc.perform(put(PREFS).header("Authorization", candidate()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pausedUntil\":null,\"levels\":[\"KHONG_CO_THAT\"]}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void prefsListBlockedCompaniesWithNames() throws Exception {
        UUID id = saveInvitation(user);
        decline(id, true).andExpect(status().isNoContent());

        mvc.perform(get(PREFS).header("Authorization", candidate()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.blockedCompanies.length()").value(1))
            .andExpect(jsonPath("$.blockedCompanies[0].companyId").value(company.toString()))
            .andExpect(jsonPath("$.blockedCompanies[0].companyName").value("Công ty A"));
    }

    @Test
    void unblockRemovesBlock() throws Exception {
        UUID id = saveInvitation(user);
        decline(id, true).andExpect(status().isNoContent());

        mvc.perform(delete("/recruitment/me/invitation-blocks/" + company)
                .header("Authorization", candidate()))
            .andExpect(status().isNoContent());

        mvc.perform(get(PREFS).header("Authorization", candidate()))
            .andExpect(jsonPath("$.blockedCompanies.length()").value(0));
    }

    @Test
    void hrTokenIs403() throws Exception {
        mvc.perform(get(LIST).header("Authorization", token(UUID.randomUUID(), Role.HR, company)))
            .andExpect(status().isForbidden());
    }

    @Test
    void filtersByStatus() throws Exception {
        saveInvitation(user);
        saveInvitation(user, company, "Công ty A", InvitationStatus.DECLINED, LocalDate.of(2030, 6, 30), 3);

        mvc.perform(get(LIST + "?status=DECLINED").header("Authorization", candidate()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].status").value("DECLINED"));
    }
}
