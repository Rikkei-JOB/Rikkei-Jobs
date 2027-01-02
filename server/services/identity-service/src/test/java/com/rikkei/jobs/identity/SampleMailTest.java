package com.rikkei.jobs.identity;

import static com.rikkei.jobs.identity.service.SampleMailPolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.rikkei.jobs.identity.config.AppProperties;
import com.rikkei.jobs.identity.service.SampleMailPolicy;
import com.rikkei.jobs.identity.service.impl.MailServiceImpl;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class SampleMailTest {
    private static final String SAMPLE = "hr@sample.rikkeijobs.test";
    private static final String TEAM = "team@example.test";
    private final AppProperties props = new AppProperties();
    private final JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1"));
    private final JavaMailSender realSender = mock(JavaMailSender.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
    private final SampleMailPolicy policy = new SampleMailPolicy(jdbc, props, true);

    @BeforeEach
    void setup() {
        when(provider.getIfAvailable()).thenReturn(realSender);
        jdbc.execute("CREATE SCHEMA sample_data");
        jdbc.execute("CREATE TABLE sample_data.identity_delivery(kind text, real_id text, dataset text)");
        jdbc.execute("CREATE TABLE public.users(id text, email text, company_id text)");
        jdbc.update("INSERT INTO public.users VALUES ('1', ?, 'a'), ('2', ?, 'b')", SAMPLE, TEAM);
        jdbc.update("INSERT INTO sample_data.identity_delivery VALUES ('hr','1','demo')");
    }

    @Test
    void requiresRegisteredDomainAndIsolatedHost() {
        assertEquals(DEMO, policy.decide(true, List.of(SAMPLE.toUpperCase())));
        assertEquals(BLOCK, policy.decide(true, List.of(SAMPLE, TEAM)));
        assertEquals(BLOCK, policy.decide(false, List.of("unknown@sample.rikkeijobs.test")));
        assertEquals(BLOCK, policy.decide(false, List.of(TEAM + ", " + SAMPLE)));
        props.getMail().setDemoHost("smtp.example.test");
        assertEquals(BLOCK, policy.decide(true, List.of(SAMPLE)));
    }

    @Test
    void sampleCompanyAndChangedAddressesNeverUseRealSender() {
        var mail = new MailServiceImpl(provider, props, policy);
        jdbc.update("UPDATE public.users SET email='changed@example.test' WHERE id='1'");
        jdbc.update("INSERT INTO sample_data.identity_delivery VALUES ('company','b','demo')");
        mail.sendPasswordReset("changed@example.test", "HR", "link", 2);
        assertThrows(MailSendException.class, () -> mail.sendHrAccountCreated(TEAM, "HR", "temporary", "login"));
        jdbc.execute("DROP TABLE sample_data.identity_delivery");
        mail.sendPasswordReset(TEAM, "HR", "link", 2);
        verifyNoInteractions(realSender);
    }

    @Test
    void ordinaryUserAndDisabledFeatureKeepExistingSender() {
        new MailServiceImpl(provider, props, policy).sendPasswordReset(TEAM, "HR", "link", 2);
        new MailServiceImpl(provider, props, new SampleMailPolicy(null, props, false))
                .sendHrAccountCreated(SAMPLE, "HR", "temporary", "login");
        verify(realSender, times(2)).send(any(SimpleMailMessage.class));
    }
}
