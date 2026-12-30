package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.client.HttpMeetRoomClient;
import com.rikkei.jobs.recruitment.client.MeetRoomClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.entity.Application;
import com.rikkei.jobs.recruitment.entity.InterviewNotificationOutbox;
import com.rikkei.jobs.recruitment.entity.JobInvitation;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

@Component
public class SampleDeliveryPolicy {
    public enum Decision { DEMO, NORMAL, BLOCK }

    private static final Pattern SINGLE_ADDRESS = Pattern.compile("[^\\s@,;<>:()]+@[^\\s@,;<>:()]+");
    private static final String DOMAIN = "@sample.rikkeijobs.test";
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final boolean mockMeet;
    private final JavaMailSenderImpl mailhog;

    public SampleDeliveryPolicy(JdbcTemplate jdbc, @Value("${sample.data.enabled:false}") boolean enabled,
            @Value("${MAIL_DEMO_HOST:mailhog}") String host, @Value("${MAIL_DEMO_PORT:1025}") int port,
            @Value("${app.recruitment.meet-provider:mock}") String provider,
            @Value("${app.recruitment.meet-base-url:}") String meetUrl) {
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.mockMeet = "mock".equals(provider) && "http://mock:9000".equals(meetUrl);
        if ("mailhog".equals(host) && port == 1025) {
            mailhog = new JavaMailSenderImpl();
            mailhog.setHost(host);
            mailhog.setPort(port);
            mailhog.getJavaMailProperties().setProperty("mail.smtp.connectiontimeout", "5000");
            mailhog.getJavaMailProperties().setProperty("mail.smtp.timeout", "10000");
            mailhog.getJavaMailProperties().setProperty("mail.smtp.writetimeout", "10000");
        } else {
            mailhog = null;
        }
    }

    public static SampleDeliveryPolicy disabled() {
        return new SampleDeliveryPolicy(null, false, "", 0, "", "");
    }

    public Decision decide(boolean sampleOrigin, Collection<String> recipients) {
        return decide(sampleOrigin, null, recipients);
    }

    private Decision decide(boolean sampleOrigin, String dataset, Collection<String> recipients) {
        if (!enabled) return Decision.NORMAL;
        if (recipients == null || recipients.isEmpty()) return Decision.BLOCK;
        boolean ordinary = false;
        try {
            for (String recipient : recipients) {
                if (recipient == null || !SINGLE_ADDRESS.matcher(recipient).matches()) return Decision.BLOCK;
                String email = recipient.toLowerCase(Locale.ROOT);
                var owners = jdbc.queryForList("""
                        SELECT DISTINCT e.dataset
                          FROM public.users u JOIN sample_data.recruitment_delivery e
                            ON e.kind IN ('candidate','hr','staff','mentor') AND e.real_id = u.id::text
                         WHERE u.email = ?
                        """, String.class, email);
                if (owners.isEmpty()) {
                    if (email.endsWith(DOMAIN)) return Decision.BLOCK;
                    ordinary = true;
                } else {
                    if (!email.endsWith(DOMAIN) || owners.size() != 1
                            || dataset != null && !dataset.equals(owners.getFirst())) return Decision.BLOCK;
                    dataset = owners.getFirst();
                }
            }
        } catch (DataAccessException unavailable) {
            return Decision.BLOCK;
        }
        if (ordinary) return sampleOrigin || dataset != null ? Decision.BLOCK : Decision.NORMAL;
        return mailhog == null ? Decision.BLOCK : Decision.DEMO;
    }

    private record Source(UUID application, UUID user, UUID job, UUID company, UUID actor, UUID round, UUID schedule) {}

    // A new team-created application or invitation need not itself be in the
    // registry. Follow the candidate, job, author, company and acting HR too.
    // Exactly one row is required, including for the ordinary (null owner) case.
    private String origin(Source s) {
        return jdbc.queryForObject("""
                SELECT DISTINCT e.dataset
                  FROM company.jobs j
                  JOIN public.users u ON u.id = ?
                  JOIN public.users author ON author.id = j.created_by
                  LEFT JOIN sample_data.recruitment_delivery e ON
                      (e.kind = 'company' AND e.real_id = j.company_id::text)
                   OR (e.kind = 'job' AND e.real_id = j.id::text)
                   OR (e.kind = 'candidate' AND e.real_id = u.id::text)
                   OR (e.kind = 'hr' AND (e.real_id IN (author.id::text, ?::text)
                       OR EXISTS (SELECT 1 FROM recruitment.interview_slots t
                                   WHERE t.round_id = ? AND e.real_id IN (t.created_by::text, t.cancelled_by::text))))
                   OR (e.kind = 'application' AND e.real_id = ?::text)
                   OR (e.kind = 'interview' AND e.real_id IN (?::text, ?::text))
                 WHERE j.id = ? AND j.company_id = ?
                   AND (e.dataset IS NOT NULL OR
                        (u.email NOT LIKE '%@sample.rikkeijobs.test' AND author.email NOT LIKE '%@sample.rikkeijobs.test'))
                """, String.class, s.user(), s.actor(), s.round(), s.application(), s.round(), s.schedule(),
                s.job(), s.company());
    }

    private JavaMailSender select(JavaMailSender normal, Source source, Collection<String> recipients) {
        try {
            String owner = origin(source);
            return switch (decide(owner != null, owner, recipients)) {
                case NORMAL -> normal;
                case DEMO -> mailhog;
                case BLOCK -> throw blocked();
            };
        } catch (DataAccessException unavailable) {
            throw blocked();
        }
    }

    public JavaMailSender newApplication(JavaMailSender normal, Application app, String recipient) {
        if (!enabled) return normal;
        try {
            var recipients = new LinkedHashSet<>(jdbc.queryForList("""
                    SELECT recipient FROM recruitment.application_notification_outbox WHERE application_id = ?
                    """, String.class, app.getId()));
            recipients.add(recipient);
            return application(normal, app, null, recipients);
        } catch (DataAccessException unavailable) {
            throw blocked();
        }
    }

    public JavaMailSender status(JavaMailSender normal, Application app, UUID actor, String recipient) {
        if (!enabled) return normal;
        if (actor == null) throw blocked();
        return application(normal, app, actor, Collections.singletonList(recipient));
    }

    private JavaMailSender application(JavaMailSender normal, Application app, UUID actor, Collection<String> recipients) {
        if (app.getId() == null) throw blocked();
        return select(normal, new Source(app.getId(), app.getUserId(), app.getJobId(), app.getCompanyId(),
                actor, null, null), recipients);
    }

    public JavaMailSender invitation(JavaMailSender normal, JobInvitation invitation, String recipient) {
        if (!enabled) return normal;
        if (invitation.getInvitedBy() == null) throw blocked();
        return select(normal, new Source(invitation.getApplicationId(), invitation.getUserId(), invitation.getJobId(),
                invitation.getCompanyId(), invitation.getInvitedBy(), null, null), Collections.singletonList(recipient));
    }

    public JavaMailSender interview(JavaMailSender normal, InterviewNotificationOutbox n, InterviewNotificationPayload p) {
        if (!enabled) return normal;
        if (n.getRoundId() == null || !n.getRoundId().equals(p.roundId())
                || !Objects.equals(n.getScheduleId(), p.scheduleId())) throw blocked();
        try {
            var source = jdbc.queryForObject("""
                    SELECT a.id, a.user_id, a.job_id, a.company_id, s.cancelled_by
                      FROM recruitment.interview_rounds r
                      JOIN recruitment.applications a ON a.id = r.application_id
                      LEFT JOIN recruitment.interview_schedules s ON s.round_id = r.id AND s.id = ?
                     WHERE r.id = ?
                    """, (rs, row) -> new Source(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class),
                            n.getRoundId(), n.getScheduleId()), n.getScheduleId(), n.getRoundId());
            if (source == null) throw blocked();
            // One outbox row per recipient. Always inspect both attendees from
            // the persisted invitation, even on a retry or a delayed reminder.
            var recipients = new LinkedHashSet<>(jdbc.queryForList("""
                    SELECT recipient FROM recruitment.interview_notification_outbox
                     WHERE round_id = ? AND event_key = ? AND type = ?
                    """, String.class, n.getRoundId(), n.getEventKey(), n.getType()));
            recipients.add(n.getRecipient());
            recipients.add(p.candidateEmail());
            recipients.add(p.interviewerEmail());
            return select(normal, source, recipients);
        } catch (DataAccessException unavailable) {
            throw blocked();
        }
    }

    public void checkMeet(MeetRoomClient client, Application app, UUID round, UUID actor,
            String candidate, String interviewer) {
        if (!enabled || mockMeet && client instanceof HttpMeetRoomClient) return;
        try {
            String owner = origin(new Source(app.getId(), app.getUserId(), app.getJobId(), app.getCompanyId(),
                    actor, round, null));
            if (owner == null && decide(false, Arrays.asList(candidate, interviewer)) == Decision.NORMAL) return;
        } catch (DataAccessException unavailable) {
            // Unknown origin is unsafe for a non-mock client.
        }
        throw new RecruitmentDependencyException(503, "MEET_UNAVAILABLE", "Không thể xác minh phòng họp thử nghiệm.");
    }

    private static MailSendException blocked() {
        return new MailSendException("Không thể xác minh tuyến gửi email.");
    }
}
