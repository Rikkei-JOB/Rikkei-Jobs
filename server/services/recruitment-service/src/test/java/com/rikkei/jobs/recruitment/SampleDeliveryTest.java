package com.rikkei.jobs.recruitment;

import static com.rikkei.jobs.recruitment.service.SampleDeliveryPolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.repository.*;
import com.rikkei.jobs.recruitment.service.*;
import com.rikkei.jobs.recruitment.service.impl.*;
import jakarta.mail.internet.MimeMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers
class SampleDeliveryTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    private static JdbcTemplate jdbc;
    private static final String SAMPLE = "candidate@sample.rikkeijobs.test";
    private static final String TEAM = "team@example.test";
    private final UUID user = UUID.randomUUID(), job = UUID.randomUUID(), company = UUID.randomUUID();
    private final UUID hr = UUID.randomUUID(), app = UUID.randomUUID(), round = UUID.randomUUID();
    private final JavaMailSender realSender = mock(JavaMailSender.class);
    private final SampleDeliveryPolicy policy = new SampleDeliveryPolicy(jdbc, true, "mailhog", 1025,
            "google", "http://mock:9000");

    @BeforeAll
    static void database() throws Exception {
        jdbc = new JdbcTemplate(new DriverManagerDataSource(postgres.getJdbcUrl(),
                postgres.getUsername(), postgres.getPassword()));
        jdbc.execute("""
                CREATE TABLE public.users(id uuid, email text, company_id uuid);
                CREATE SCHEMA company;
                CREATE TABLE company.jobs(id uuid, company_id uuid, created_by uuid);
                CREATE SCHEMA recruitment;
                CREATE TABLE recruitment.applications(id uuid, user_id uuid, job_id uuid, company_id uuid);
                CREATE TABLE recruitment.application_notification_outbox(application_id uuid, recipient text);
                CREATE TABLE recruitment.interview_notification_outbox(round_id uuid, event_key text, type text, recipient text);
                CREATE TABLE recruitment.interview_rounds(id uuid, application_id uuid, interviewer_email text);
                CREATE TABLE recruitment.interview_slots(id uuid, round_id uuid, created_by uuid, cancelled_by uuid);
                CREATE TABLE recruitment.interview_schedules(id uuid, round_id uuid, slot_id uuid, cancelled_by uuid);
                """);
        Path sql = Path.of("../../../scripts/sample-data/sql");
        jdbc.execute(Files.readString(sql.resolve("001-registry.sql")));
        jdbc.execute(Files.readString(sql.resolve("002-sample-views.sql")));
        jdbc.update("INSERT INTO sample_data.datasets VALUES ('demo','shared',1,'v1','seed',current_date,'full','READY')");
    }

    @BeforeEach
    void setup() {
        jdbc.update("INSERT INTO public.users VALUES (?,?,null),(?,?,?)", user, SAMPLE, hr, TEAM, company);
        jdbc.update("INSERT INTO company.jobs VALUES (?,?,?)", job, company, hr);
        jdbc.update("INSERT INTO recruitment.applications VALUES (?,?,?,?)", app, user, job, company);
        jdbc.update("INSERT INTO recruitment.interview_rounds VALUES (?,?,?)", round, app, TEAM);
    }

    @AfterEach
    void clear() {
        jdbc.execute("TRUNCATE public.users, company.jobs, recruitment.applications, recruitment.interview_rounds, "
                + "recruitment.interview_slots, recruitment.interview_schedules, sample_data.entries, sample_data.edges");
    }

    private void register(String kind, UUID id) {
        jdbc.update("""
                INSERT INTO sample_data.entries VALUES ('demo','shared',1,?,?,'demo',?,'fingerprint','v1')
                """, kind, kind, id.toString());
    }

    @Test
    void delayedReminder() {
        var notification = new InterviewNotificationOutbox();
        notification.setType("REMINDER_1H");
        notification.setRoundId(round);
        notification.setRecipient(TEAM);
        var calendar = mock(InterviewCalendarWriter.class);
        when(calendar.payload(notification)).thenReturn(new InterviewNotificationPayload(null, round, "round",
                "company", "candidate", SAMPLE, TEAM, null, null, null));
        var sender = new SmtpInterviewMailSender(realSender, calendar, TEAM, "http://web", policy);
        register("candidate", user);
        assertEquals(BLOCK, policy.decide(true, List.of(SAMPLE, TEAM)));
        assertEquals(DEMO, policy.decide(true, List.of(SAMPLE)));
        assertThrows(MailSendException.class, () -> sender.send(notification));
        notification.setRecipient(SAMPLE);
        assertThrows(MailSendException.class, () -> sender.send(notification));
        jdbc.update("DELETE FROM sample_data.entries");
        assertEquals(BLOCK, policy.decide(true, List.of(SAMPLE)));
        verifyNoInteractions(realSender);
    }

    @Test
    void delayedReminderWithOnlyOrdinaryAddressesStillChecksJobAuthor() {
        jdbc.update("UPDATE public.users SET email='candidate@example.test' WHERE id=?", user);
        register("hr", hr);
        var n = new InterviewNotificationOutbox();
        n.setRoundId(round);
        n.setRecipient(TEAM);
        n.setType("REMINDER_24H");
        var calendar = mock(InterviewCalendarWriter.class);
        when(calendar.payload(n)).thenReturn(new InterviewNotificationPayload(null, round, "round", "company",
                "candidate", "candidate@example.test", TEAM, null, null, null));
        assertThrows(MailSendException.class, () ->
                new SmtpInterviewMailSender(realSender, calendar, TEAM, "http://web", policy).send(n));
        verifyNoInteractions(realSender);
    }

    @Test
    void sampleHrCancellingOrdinaryScheduleBlocksCancellation() {
        UUID schedule = UUID.randomUUID();
        UUID slot = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        jdbc.update("INSERT INTO recruitment.interview_slots VALUES (?, ?, ?, null)", slot, round, hr);
        jdbc.update("INSERT INTO recruitment.interview_schedules VALUES (?, ?, ?, ?)", schedule, round, slot, actor);
        checkCancellation("CANCELLATION", schedule, actor);
    }

    @Test
    void sampleHrRemovingOrdinarySlotsBlocksProposalUpdate() {
        UUID actor = UUID.randomUUID();
        jdbc.update("INSERT INTO recruitment.interview_slots VALUES (?, ?, ?, ?)", UUID.randomUUID(), round, hr, actor);
        checkCancellation("PROPOSAL_UPDATED", null, actor);
    }

    private void checkCancellation(String type, UUID schedule, UUID actor) {
        String candidate = "candidate@example.test";
        jdbc.update("UPDATE public.users SET email=? WHERE id=?", candidate, user);
        jdbc.update("INSERT INTO public.users VALUES (?, ?, ?)", actor, "hr@sample.rikkeijobs.test", company);
        var n = new InterviewNotificationOutbox();
        n.setRoundId(round);
        n.setScheduleId(schedule);
        n.setRecipient(candidate);
        n.setType(type);
        var payload = new InterviewNotificationPayload(schedule, round, "round", "company",
                "candidate", candidate, TEAM, null, null, null);
        var calendar = mock(InterviewCalendarWriter.class);
        when(calendar.payload(n)).thenReturn(payload);
        var sender = new SmtpInterviewMailSender(realSender, calendar, TEAM, "http://web", policy);
        assertSame(realSender, policy.interview(realSender, n, payload));
        register("hr", actor);
        assertThrows(MailSendException.class, () -> sender.send(n));
        verifyNoInteractions(realSender);
    }

    @Test
    void sampleCompanyBlocksAllApplicationAndInvitationPaths() {
        register("company", company);
        var a = application();
        var history = new ApplicationStatusHistory();
        history.setActorId(hr);
        var invitation = new JobInvitation();
        invitation.setJobId(job);
        invitation.setUserId(user);
        invitation.setCompanyId(company);
        invitation.setInvitedBy(hr);
        assertThrows(MailSendException.class, () -> new SmtpApplicationMailSender(realSender, TEAM, policy)
                .sendNewApplication(UUID.randomUUID(), TEAM, a));
        assertThrows(MailSendException.class, () -> new SmtpApplicationStatusMailSender(realSender,
                mock(OfferRepository.class), TEAM, "http://web", policy)
                .send(UUID.randomUUID(), TEAM, history, a));
        assertThrows(MailSendException.class, () -> new SmtpInvitationMailSender(realSender, TEAM, "http://web", policy)
                .send(UUID.randomUUID(), TEAM, invitation));
        verifyNoInteractions(realSender);
    }

    @Test
    void splitOutboxDoesNotDeliverOneSideOfAMixedEvent() {
        jdbc.update("UPDATE public.users SET email='candidate@example.test' WHERE id=?", user);
        jdbc.update("INSERT INTO public.users VALUES (?, ?, ?)", UUID.randomUUID(), SAMPLE, company);
        jdbc.update("INSERT INTO recruitment.application_notification_outbox VALUES (?, ?)", app, SAMPLE);
        assertThrows(MailSendException.class, () -> new SmtpApplicationMailSender(realSender, TEAM, policy)
                .sendNewApplication(UUID.randomUUID(), TEAM, application()));
        verifyNoInteractions(realSender);
    }

    @Test
    void senderUsesDedicatedMailhogAndRejectsDifferentOwners() {
        register("candidate", user);
        var demo = assertInstanceOf(JavaMailSenderImpl.class, policy.newApplication(realSender, application(), SAMPLE));
        assertEquals("mailhog", demo.getHost());
        assertEquals(1025, demo.getPort());
        jdbc.update("INSERT INTO sample_data.datasets VALUES ('demo','other',1,'v1','seed',current_date,'full','READY')");
        jdbc.update("INSERT INTO sample_data.entries VALUES ('demo','other',1,'company','company','demo',?,'f','v1')",
                company.toString());
        assertThrows(MailSendException.class, () -> policy.newApplication(realSender, application(), SAMPLE));
        verifyNoInteractions(realSender);
    }

    private Application application() {
        var a = new Application();
        a.setId(app);
        a.setJobId(job);
        a.setUserId(user);
        a.setCompanyId(company);
        a.setStatus(ApplicationStatus.INTERVIEW);
        return a;
    }

    @Test
    void missingMailhogAndMissingOriginFailClosed() {
        register("candidate", user);
        var unsafe = new SampleDeliveryPolicy(jdbc, true, "smtp.example.test", 1025, "mock", "http://mock:9000");
        assertEquals(BLOCK, unsafe.decide(true, List.of(SAMPLE)));
        assertThrows(MailSendException.class, () -> new SmtpApplicationMailSender(realSender, TEAM, policy)
                .sendNewApplication(UUID.randomUUID(), TEAM, new Application()));
        verifyNoInteractions(realSender);
    }

    @Test
    void ordinarySourceKeepsRealSenderAndDisabledFeatureSkipsRegistry() {
        jdbc.update("UPDATE public.users SET email='candidate@example.test' WHERE id=?", user);
        when(realSender.createMimeMessage()).thenAnswer(call -> new JavaMailSenderImpl().createMimeMessage());
        new SmtpApplicationMailSender(realSender, TEAM, policy)
                .sendNewApplication(UUID.randomUUID(), TEAM, application());
        var disabled = new SampleDeliveryPolicy(null, false, "", 0, "google", "");
        new SmtpApplicationMailSender(realSender, TEAM, disabled)
                .sendNewApplication(UUID.randomUUID(), TEAM, application());
        verify(realSender, times(2)).send(any(MimeMessage.class));
    }

    @Test
    void changedMeetProviderOrUrlStopsPickBeforeCallingClient() {
        register("job", job);
        var meet = mock(MeetRoomClient.class);
        var apps = mock(ApplicationRepository.class);
        var rounds = mock(InterviewRoundRepository.class);
        var slots = mock(InterviewSlotRepository.class);
        var identities = mock(IdentityCandidateClient.class);
        var interview = new InterviewRound();
        interview.setId(round);
        interview.setResult(InterviewRoundResult.PENDING);
        interview.setInterviewerEmail(TEAM);
        var slot = new InterviewSlot();
        slot.setId(UUID.randomUUID());
        slot.setRoundId(round);
        slot.setStartAt(Instant.now().plusSeconds(3600));
        slot.setEndAt(slot.getStartAt().plusSeconds(1800));
        slot.setStatus("OPEN");
        slot.setCreatedBy(hr);
        when(rounds.findApplicationIdByRoundId(round)).thenReturn(Optional.of(app));
        when(rounds.findForUpdate(round)).thenReturn(Optional.of(interview));
        when(apps.findForUpdate(app)).thenReturn(Optional.of(application()));
        when(slots.findById(slot.getId())).thenReturn(Optional.of(slot));
        when(identities.get(user)).thenReturn(new CandidateIdentity(user, "candidate", SAMPLE));
        for (var config : List.of(policy,
                new SampleDeliveryPolicy(jdbc, true, "mailhog", 1025, "mock", "https://outside.invalid"))) {
            var service = new InterviewSchedulingService(apps, rounds, slots, mock(InterviewScheduleRepository.class),
                    mock(InterviewResourceLock.class), identities, meet, mock(InterviewNotifications.class),
                    mock(CandidateNotificationService.class), mock(JdbcTemplate.class), Clock.systemUTC(),
                    mock(InterviewLifecycleService.class), config);
            assertThrows(RecruitmentDependencyException.class,
                    () -> service.pick(new AuthPrincipal(user, Role.CANDIDATE, null), round, slot.getId()));
        }
        verifyNoInteractions(meet);
    }
}
