package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * DN-03: ứng viên nộp đơn thì lời mời tương ứng tự chuyển sang APPLIED.
 *
 * <p>Khớp theo (job_id, user_id) chứ không theo id lời mời do client gửi: đúng cả khi ứng viên vào JD
 * bằng đường khác, và frontend không thể quên truyền gì cả.
 */
class InvitationAppliedHookTest extends ApplicationIntegrationSupport {

    private static final String MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    private UUID saveInvitation(UUID jobId, UUID userId, InvitationStatus status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            insert into recruitment.job_invitations
              (id, job_id, user_id, company_id, company_name, job_title, job_level, job_deadline,
               message, match_score, status, invited_by, created_at)
            values (?,?,?,?,'Công ty A','Backend Developer Java','JUNIOR',?,?,78,?,?,?)
            """, id, jobId, userId, company, LocalDate.of(2030, 6, 30), MESSAGE, status.name(),
            UUID.randomUUID(), Timestamp.from(NOW));
        return id;
    }

    private Map<String, Object> invitationRow(UUID id) {
        return jdbc.queryForMap("select * from recruitment.job_invitations where id=?", id);
    }

    @Test
    void applyingMarksInvitationApplied() throws Exception {
        UUID invitation = saveInvitation(job, user, InvitationStatus.SENT);

        UUID applicationId = apply();

        var row = invitationRow(invitation);
        assertThat(row.get("status")).isEqualTo("APPLIED");
        assertThat(row.get("application_id")).isEqualTo(applicationId);
        assertThat(row.get("responded_at")).isNotNull();
    }

    @Test
    void appliedWithoutInvitationPathWorks() throws Exception {
        // Ứng viên vào thẳng trang JD, không đi qua trang lời mời — không có gì phải truyền lên.
        UUID invitation = saveInvitation(job, user, InvitationStatus.SENT);

        apply();

        assertThat(invitationRow(invitation).get("status")).isEqualTo("APPLIED");
    }

    @Test
    void declinedInvitationStaysDeclined() throws Exception {
        UUID invitation = saveInvitation(job, user, InvitationStatus.DECLINED);

        apply();

        var row = invitationRow(invitation);
        assertThat(row.get("status")).isEqualTo("DECLINED");
        assertThat(row.get("application_id")).isNull();
    }

    @Test
    void invitationForAnotherJobIsUntouched() throws Exception {
        UUID other = saveInvitation(UUID.randomUUID(), user, InvitationStatus.SENT);

        apply();

        assertThat(invitationRow(other).get("status")).isEqualTo("SENT");
    }

    @Test
    void invitationForAnotherCandidateIsUntouched() throws Exception {
        UUID other = saveInvitation(job, UUID.randomUUID(), InvitationStatus.SENT);

        apply();

        assertThat(invitationRow(other).get("status")).isEqualTo("SENT");
    }

    @Test
    void noInvitationIsNoop() throws Exception {
        UUID applicationId = apply();

        assertThat(applicationId).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from recruitment.job_invitations", Long.class)).isZero();
    }

    @Test
    void rollbackLeavesInvitationSent() throws Exception {
        UUID invitation = saveInvitation(job, user, InvitationStatus.SENT);
        // Hạn nộp đã qua: ApplicationWriteServiceImpl ném lỗi sau khi transaction đã mở.
        org.mockito.Mockito.when(jobs.getContext(job))
            .thenReturn(context("APPROVED", NOW.plusSeconds(3600), false))
            .thenReturn(context("APPROVED", NOW.minusSeconds(1), false));

        assertThatThrownBy(this::apply).isInstanceOf(Throwable.class);

        var row = invitationRow(invitation);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("application_id")).isNull();
    }
}
