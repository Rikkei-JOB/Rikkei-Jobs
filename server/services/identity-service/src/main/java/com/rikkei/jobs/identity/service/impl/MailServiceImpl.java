package com.rikkei.jobs.identity.service.impl;

import com.rikkei.jobs.identity.config.AppProperties;
import com.rikkei.jobs.identity.service.MailService;
import com.rikkei.jobs.identity.service.SampleMailPolicy;
import java.util.Collections;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MailServiceImpl implements MailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AppProperties properties;
    private final SampleMailPolicy policy;
    private volatile JavaMailSenderImpl demoSender;

    public MailServiceImpl(ObjectProvider<JavaMailSender> provider, AppProperties properties) {
        this(provider, properties, new SampleMailPolicy(null, properties, false));
    }

    @Autowired
    public MailServiceImpl(ObjectProvider<JavaMailSender> provider, AppProperties properties, SampleMailPolicy policy) {
        this.mailSenderProvider = provider;
        this.properties = properties;
        this.policy = policy;
    }

    private JavaMailSenderImpl demoSender() {
        if (demoSender == null) {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost(properties.getMail().getDemoHost());
            sender.setPort(properties.getMail().getDemoPort());
            sender.getJavaMailProperties().setProperty("mail.smtp.connectiontimeout", "5000");
            sender.getJavaMailProperties().setProperty("mail.smtp.timeout", "10000");
            sender.getJavaMailProperties().setProperty("mail.smtp.writetimeout", "10000");
            demoSender = sender;
        }
        return demoSender;
    }

    /** Email thuộc miền ảo cấu hình ở app.mail.demo-domains thì gửi vào hộp thư giả (MailHog), còn lại ra SMTP thật. */
    private JavaMailSender senderFor(String to) {
        var decision = policy.decide(false, Collections.singletonList(to));
        if (decision == SampleMailPolicy.Decision.BLOCK) return null;
        if (decision == SampleMailPolicy.Decision.DEMO) {
            var target = demoSender();
            return "mailhog".equals(target.getHost()) && target.getPort() == 1025 ? target : null;
        }
        int at = to == null ? -1 : to.lastIndexOf('@');
        if (at >= 0) {
            String domain = to.substring(at + 1).trim().toLowerCase(Locale.ROOT);
            boolean demo = properties.getMail().getDemoDomains().stream()
                    .anyMatch(d -> d != null && d.trim().equalsIgnoreCase(domain));
            if (demo) return demoSender();
        }
        return mailSenderProvider.getIfAvailable();
    }

    @Override
    public void sendPasswordReset(String to, String fullName, String link, long validMinutes) {
        if (!properties.getMail().isEnabled()) {
            log.info("[mail disabled] Bỏ qua email đặt lại mật khẩu.");
            return;
        }
        JavaMailSender mailSender = senderFor(to);
        if (mailSender == null) {
            log.warn("Không thể định tuyến email đặt lại mật khẩu.");
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(properties.getMail().getFrom());
            message.setTo(to);
            message.setSubject("Đặt lại mật khẩu Rikkei Jobs");
            message.setText("Xin chào " + fullName + ",\n\n"
                    + "Bạn vừa yêu cầu đặt lại mật khẩu. Mở liên kết sau để đặt mật khẩu mới "
                    + "(hiệu lực " + validMinutes + " phút, chỉ dùng một lần):\n\n"
                    + link + "\n\n"
                    + "Nếu bạn không yêu cầu, hãy bỏ qua email này.");
            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Không gửi được email đặt lại mật khẩu ({})", e.getClass().getSimpleName());
        }
    }

    @Override
    public void sendHrAccountCreated(String to, String fullName, String tempPassword, String loginUrl) {
        if (!properties.getMail().isEnabled()) {
            // Không ghi mật khẩu tạm ra log.
            log.info("[mail disabled] Bỏ qua email tài khoản HR cho {}", to);
            return;
        }
        JavaMailSender mailSender = senderFor(to);
        if (mailSender == null) {
            // Mail bật mà không có sender thì coi là gửi lỗi, để không tạo user mà HR không nhận được mật khẩu.
            throw new MailSendException("Chưa cấu hình JavaMailSender");
        }
        // Không bắt MailException: để InternalUserService quyết định (huỷ việc tạo user).
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getMail().getFrom());
        message.setTo(to);
        message.setSubject("Tài khoản HR Rikkei Jobs của bạn");
        message.setText("Xin chào " + fullName + ",\n\n"
                + "Tài khoản HR Rikkei Jobs của bạn đã được tạo.\n\n"
                + "Email đăng nhập: " + to + "\n"
                + "Mật khẩu tạm: " + tempPassword + "\n"
                + "Đăng nhập tại: " + loginUrl + "\n\n"
                + "Bạn sẽ phải đổi mật khẩu ở lần đăng nhập đầu tiên.");
        mailSender.send(message);
    }
}
