package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.recruitment.entity.JobInvitation;
import com.rikkei.jobs.recruitment.service.impl.SmtpInvitationMailSender;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDate;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;

/** DN-03: thư lời mời mang lời nhắn của HR nhưng không mang danh tính của HR. */
class SmtpInvitationMailSenderTest {

    private static final String HR_MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    private JobInvitation invitation() {
        JobInvitation invitation = new JobInvitation();
        invitation.setId(UUID.randomUUID());
        invitation.setCompanyName("RikkeiSoft");
        invitation.setJobTitle("Backend Developer Java");
        invitation.setJobLevel("JUNIOR");
        invitation.setJobDeadline(LocalDate.of(2027, 1, 3));
        invitation.setMessage(HR_MESSAGE);
        invitation.setInvitedBy(UUID.randomUUID());
        return invitation;
    }

    private MimeMessage send(JobInvitation invitation, UUID notificationId) throws Exception {
        var sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        new SmtpInvitationMailSender(sender, "no-reply@example.test", "http://localhost:3000")
            .send(notificationId, "candidate@example.test", invitation);
        var sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(sent.capture());
        var message = sent.getValue();
        message.saveChanges();
        return message;
    }

    @Test
    void emailCarriesJobAndHrMessage() throws Exception {
        var invitation = invitation();
        var message = send(invitation, UUID.randomUUID());

        assertThat(message.getSubject())
            .isEqualTo("Lời mời ứng tuyển: Backend Developer Java tại RikkeiSoft");
        assertThat(message.getContent().toString())
            .contains(HR_MESSAGE)
            .contains("RikkeiSoft")
            .contains("03/01/2027")
            .contains("/candidate/invitations");
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("candidate@example.test");
    }

    @Test
    void emailNeverNamesTheHr() throws Exception {
        var invitation = invitation();
        var message = send(invitation, UUID.randomUUID());

        String whole = message.getSubject() + "\n" + message.getContent();
        assertThat(whole).doesNotContain(invitation.getInvitedBy().toString());
    }

    @Test
    void emailMessageIdIsStable() throws Exception {
        UUID notificationId = UUID.randomUUID();
        var first = send(invitation(), notificationId);
        var second = send(invitation(), notificationId);

        first.saveChanges();
        second.saveChanges();
        assertThat(first.getMessageID()).isEqualTo("<" + notificationId + "@rikkei-jobs.local>");
        assertThat(second.getMessageID()).isEqualTo(first.getMessageID());
    }

    @Test
    void emailWithoutLevelOrDeadlineStillSends() throws Exception {
        var invitation = invitation();
        invitation.setJobLevel(null);
        invitation.setJobDeadline(null);

        var message = send(invitation, UUID.randomUUID());

        assertThat(message.getContent().toString()).contains(HR_MESSAGE).doesNotContain("Hạn nộp");
    }
}
