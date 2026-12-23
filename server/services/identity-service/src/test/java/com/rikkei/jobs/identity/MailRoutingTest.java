package com.rikkei.jobs.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.rikkei.jobs.identity.config.AppProperties;
import com.rikkei.jobs.identity.service.impl.MailServiceImpl;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Email thật đi qua SMTP cấu hình; email thuộc miền ảo đi vào MailHog (không dùng sender thật). */
class MailRoutingTest {

    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
    private final JavaMailSender real = mock(JavaMailSender.class);
    private final AppProperties props = new AppProperties();

    private MailServiceImpl service() {
        props.getMail().setEnabled(true);
        props.getMail().setDemoDomains(List.of("rikkeisoft.com"));
        // Cổng 1 không có server nào nghe: gửi vào "MailHog" phải lỗi kết nối, chứng tỏ không đi qua sender thật.
        props.getMail().setDemoHost("127.0.0.1");
        props.getMail().setDemoPort(1);
        org.mockito.Mockito.when(provider.getIfAvailable()).thenReturn(real);
        return new MailServiceImpl(provider, props);
    }

    @Test
    void realDomainUsesConfiguredSmtp() {
        service().sendHrAccountCreated("a@gmail.com", "A", "Tmp", "http://x/login");
        verify(real).send(any(SimpleMailMessage.class));
    }

    @Test
    void demoDomainBypassesConfiguredSmtp() {
        MailServiceImpl service = service();
        org.junit.jupiter.api.Assertions.assertThrows(MailSendException.class,
                () -> service.sendHrAccountCreated("HR1@RikkeiSoft.com", "A", "Tmp", "http://x/login"));
        verify(real, never()).send(any(SimpleMailMessage.class));
        assertThat(props.getMail().getDemoDomains()).contains("rikkeisoft.com");
    }
}
