package com.rikkei.jobs.recruitment.service.impl;

import com.rikkei.jobs.recruitment.entity.JobInvitation;
import com.rikkei.jobs.recruitment.service.InvitationMailSender;
import com.rikkei.jobs.recruitment.service.SampleDeliveryPolicy;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * DN-03: thư báo ứng viên có lời mời.
 *
 * <p>Thư mang nguyên văn lời nhắn của HR vì lời nhắn đó viết cho ứng viên đọc — khác hẳn ghi chú nội bộ,
 * thứ không bao giờ được vào email. Thư <b>không</b> nhắc tên người gửi: hệ thống chưa từng lộ danh tính
 * nhân viên cho ứng viên ở bất kỳ đâu và DN-03 không mở tiền lệ đó.
 */
@Component
public class SmtpInvitationMailSender implements InvitationMailSender {

    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    private final JavaMailSender sender;
    private final SampleDeliveryPolicy policy;
    private final String from;
    private final String webBaseUrl;


    public SmtpInvitationMailSender(JavaMailSender sender, String from, String webBaseUrl) {
        this(sender, from, webBaseUrl, SampleDeliveryPolicy.disabled());
    }

    @Autowired
    public SmtpInvitationMailSender(JavaMailSender sender,
        @Value("${app.recruitment.mail-from}") String from,
        @Value("${app.recruitment.web-base-url:http://localhost:3000}") String webBaseUrl, SampleDeliveryPolicy policy) {
        this.policy = policy;
        this.sender = sender;
        this.from = from;
        this.webBaseUrl = webBaseUrl.replaceAll("/+$", "");
    }

    @Override
    public void send(UUID notificationId, String email, JobInvitation invitation) {
        try {
            JavaMailSender transport = policy.invitation(sender, invitation, email);
            var message = new MimeMessage(transport.createMimeMessage().getSession()) {
                @Override protected void updateMessageID() throws MessagingException {
                    setHeader("Message-ID", "<" + notificationId + "@rikkei-jobs.local>");
                }
            };
            var helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(email);
            helper.setSubject("Lời mời ứng tuyển: " + invitation.getJobTitle()
                + " tại " + invitation.getCompanyName());
            helper.setText(invitation.getCompanyName() + " mời bạn ứng tuyển vị trí "
                + invitation.getJobTitle() + "."
                + (invitation.getJobLevel() == null ? "" : "\nCấp độ: " + invitation.getJobLevel())
                + (invitation.getJobDeadline() == null ? ""
                    : "\nHạn nộp: " + DEADLINE.format(invitation.getJobDeadline()))
                + "\n\n" + invitation.getMessage()
                + "\n\nXem và phản hồi: " + webBaseUrl + "/candidate/invitations"
                + "\nBạn có thể từ chối lời mời, hoặc tắt nhận lời mời từ công ty này, ngay trên trang đó.");
            transport.send(message);
        } catch (MessagingException ex) {
            throw new MailPreparationException("Không thể chuẩn bị email lời mời ứng tuyển.", ex);
        }
    }
}
