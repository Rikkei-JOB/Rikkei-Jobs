package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import com.rikkei.jobs.recruitment.entity.JobInvitation;
import com.rikkei.jobs.recruitment.repository.JobInvitationRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** DN-03: hình dạng bảng lời mời và các ràng buộc bảo vệ dữ liệu. */
class InvitationPersistenceTest extends ApplicationIntegrationSupport {

    @Autowired JobInvitationRepository invitations;

    private JobInvitation invitation(UUID jobId, UUID userId) {
        JobInvitation i = new JobInvitation();
        i.setId(UUID.randomUUID());
        i.setJobId(jobId);
        i.setUserId(userId);
        i.setCompanyId(company);
        i.setCompanyName("Công ty A");
        i.setJobTitle("Backend Developer Java");
        i.setJobLevel("JUNIOR");
        i.setJobDeadline(LocalDate.of(2030, 6, 30));
        i.setMessage("Chào bạn, hồ sơ của bạn rất hợp với vị trí này, mong bạn xem qua nhé.");
        i.setMatchScore(78);
        i.setStatus(InvitationStatus.SENT);
        i.setInvitedBy(UUID.randomUUID());
        i.setCreatedAt(NOW);
        return i;
    }

    @Test
    void savesAndReadsInvitation() {
        JobInvitation saved = invitations.saveAndFlush(invitation(job, user));

        JobInvitation found = invitations.findByJobIdAndUserId(job, user).orElseThrow();
        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getCompanyName()).isEqualTo("Công ty A");
        assertThat(found.getJobTitle()).isEqualTo("Backend Developer Java");
        assertThat(found.getJobLevel()).isEqualTo("JUNIOR");
        assertThat(found.getJobDeadline()).isEqualTo(LocalDate.of(2030, 6, 30));
        assertThat(found.getMatchScore()).isEqualTo(78);
        assertThat(found.getStatus()).isEqualTo(InvitationStatus.SENT);
        assertThat(found.getApplicationId()).isNull();
        assertThat(found.getRespondedAt()).isNull();
    }

    @Test
    void rejectsDuplicateJobAndUser() {
        invitations.saveAndFlush(invitation(job, user));

        assertThatThrownBy(() -> invitations.saveAndFlush(invitation(job, user)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsMatchScoreOutOfRange() {
        JobInvitation bad = invitation(job, user);
        bad.setMatchScore(101);

        assertThatThrownBy(() -> invitations.saveAndFlush(bad))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void countsPendingPerJobAndPerCandidate() {
        invitations.saveAndFlush(invitation(job, user));
        UUID otherUser = UUID.randomUUID();
        JobInvitation declined = invitation(job, otherUser);
        declined.setStatus(InvitationStatus.DECLINED);
        invitations.saveAndFlush(declined);

        assertThat(invitations.countByJobIdAndStatus(job, InvitationStatus.SENT)).isEqualTo(1);
        assertThat(invitations.countByUserIdAndStatus(user, InvitationStatus.SENT)).isEqualTo(1);
        assertThat(invitations.countByUserIdAndStatus(otherUser, InvitationStatus.SENT)).isZero();
    }

    /** Pre-flight Ruling 2: Task 5 cần cả số lời mời lẫn số đã thành đơn trong một truy vấn. */
    @Test
    void countsInvitationsAndAppliedPerJob() {
        invitations.saveAndFlush(invitation(job, user));
        JobInvitation applied = invitation(job, UUID.randomUUID());
        applied.setStatus(InvitationStatus.APPLIED);
        invitations.saveAndFlush(applied);

        var counts = invitations.countByJobIds(java.util.List.of(job), InvitationStatus.APPLIED);
        assertThat(counts).hasSize(1);
        assertThat(counts.get(0).getJobId()).isEqualTo(job);
        assertThat(counts.get(0).getTotal()).isEqualTo(2);
        assertThat(counts.get(0).getAppliedCount()).isEqualTo(1);
    }

    @Test
    void notificationAcceptsInvitationOnly() {
        JobInvitation saved = invitations.saveAndFlush(invitation(job, user));

        int rows = jdbc.update("""
            insert into recruitment.candidate_notifications
              (id, user_id, application_id, invitation_id, event_key, type, title, body, href, created_at)
            values (?,?,null,?,?,'JOB_INVITATION','Lời mời ứng tuyển','Công ty A mời bạn.','/candidate/invitations',?)
            """, UUID.randomUUID(), user, saved.getId(), "invitation:" + saved.getId(), Timestamp.from(NOW));

        assertThat(rows).isEqualTo(1);
    }

    @Test
    void notificationRejectsBothNull() {
        assertThatThrownBy(() -> jdbc.update("""
            insert into recruitment.candidate_notifications
              (id, user_id, application_id, invitation_id, event_key, type, title, body, href, created_at)
            values (?,?,null,null,?,'JOB_INVITATION','x','y','/z',?)
            """, UUID.randomUUID(), user, "invitation:" + UUID.randomUUID(), Timestamp.from(Instant.now())))
            .isInstanceOf(DataIntegrityViolationException.class);
    }
}
