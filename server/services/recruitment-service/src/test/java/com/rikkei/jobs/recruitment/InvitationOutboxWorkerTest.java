package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.CandidateIdentity;
import com.rikkei.jobs.recruitment.client.IdentityCandidateClient;
import com.rikkei.jobs.recruitment.entity.JobInvitation;
import com.rikkei.jobs.recruitment.service.InvitationMailSender;
import com.rikkei.jobs.recruitment.service.InvitationOutboxWorker;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;

/** DN-03: email lời mời đi qua outbox, người nhận tra từ identity lúc gửi. */
class InvitationOutboxWorkerTest extends ApplicationIntegrationSupport {

    private static final String MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    @Autowired InvitationOutboxWorker worker;
    @MockBean IdentityCandidateClient identities;
    @MockBean InvitationMailSender mail;

    private void invite() throws Exception {
        mvc.perform(post("/internal/invitations")
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company))
            .header("X-Internal-Key", "dev-internal-key")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"jobId":"%s","userId":"%s","companyId":"%s","companyName":"Công ty A",
                 "jobTitle":"Backend Developer Java","jobLevel":"JUNIOR","jobDeadline":"2030-06-30",
                 "message":"%s","matchScore":78,"invitedBy":"%s"}
                """.formatted(job, user, company, MESSAGE, UUID.randomUUID())))
            .andExpect(status().isCreated());
    }

    @Test
    void sendsToLatestIdentityEmailAndMarksSent() throws Exception {
        invite();
        when(identities.get(user)).thenReturn(new CandidateIdentity(user, "Nguyễn Văn An", "an.moi@rikkei.test"));

        assertThat(worker.dispatchBatch()).isEqualTo(1);

        var email = ArgumentCaptor.forClass(String.class);
        var invitation = ArgumentCaptor.forClass(JobInvitation.class);
        verify(mail).send(any(UUID.class), email.capture(), invitation.capture());
        assertThat(email.getValue()).isEqualTo("an.moi@rikkei.test");
        assertThat(invitation.getValue().getJobTitle()).isEqualTo("Backend Developer Java");
        assertThat(jdbc.queryForObject(
            "select status from recruitment.invitation_notification_outbox", String.class)).isEqualTo("SENT");
    }

    @Test
    void failedSendIsRetriedNotLost() throws Exception {
        invite();
        when(identities.get(user)).thenReturn(new CandidateIdentity(user, "Nguyễn Văn An", "an@rikkei.test"));
        org.mockito.Mockito.doThrow(new IllegalStateException("SMTP sập"))
            .when(mail).send(any(UUID.class), eq("an@rikkei.test"), any(JobInvitation.class));

        worker.dispatchBatch();

        var row = jdbc.queryForMap("select status, attempts from recruitment.invitation_notification_outbox");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(1);
    }

    @Test
    void nothingToSendIsNoop() {
        assertThat(worker.dispatchBatch()).isZero();
    }
}
