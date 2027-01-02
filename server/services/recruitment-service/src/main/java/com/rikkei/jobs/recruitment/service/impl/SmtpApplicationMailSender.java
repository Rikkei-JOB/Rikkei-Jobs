package com.rikkei.jobs.recruitment.service.impl;

import com.rikkei.jobs.recruitment.entity.Application;
import com.rikkei.jobs.recruitment.service.ApplicationMailSender;
import com.rikkei.jobs.recruitment.service.SampleDeliveryPolicy;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.*;
import org.springframework.stereotype.Component;

@Component
public class SmtpApplicationMailSender implements ApplicationMailSender {
    private final JavaMailSender sender;
    private final SampleDeliveryPolicy policy;
    private final String from;

    public SmtpApplicationMailSender(JavaMailSender sender, String from) {
        this(sender, from, SampleDeliveryPolicy.disabled());
    }

    @Autowired
    public SmtpApplicationMailSender(JavaMailSender sender,
        @Value("${app.recruitment.mail-from}") String from, SampleDeliveryPolicy policy) {
        this.policy = policy;
        this.sender = sender; this.from = from;
    }
    @Override public void sendNewApplication(UUID notificationId, String recipient, Application application) {
        try {
            JavaMailSender transport = policy.newApplication(sender, application, recipient);
            var message = new MimeMessage(transport.createMimeMessage().getSession()) {
                @Override protected void updateMessageID() throws MessagingException {
                    setHeader("Message-ID", "<" + notificationId + "@rikkei-jobs.local>");
                }
            };
            var helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(from); helper.setTo(recipient);
            helper.setSubject("Có đơn ứng tuyển mới: " + application.getJobTitle());
            helper.setText("Công ty " + application.getCompanyName() + " nhận được đơn ứng tuyển mới.\n"
                + "Vị trí: " + application.getJobTitle() + "\nMã đơn: " + application.getId()
                + "\nVui lòng đăng nhập khu vực tuyển dụng để xem hồ sơ.");
            transport.send(message);
        } catch (MessagingException ex) { throw new MailPreparationException("Không thể chuẩn bị email ứng tuyển.", ex); }
    }
}
