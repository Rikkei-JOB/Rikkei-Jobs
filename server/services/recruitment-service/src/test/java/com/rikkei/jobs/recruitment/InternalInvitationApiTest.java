package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** DN-03: recruitment là nơi quyết định cuối cùng "có được phép làm phiền ứng viên này không". */
class InternalInvitationApiTest extends ApplicationIntegrationSupport {

    @org.springframework.beans.factory.annotation.Autowired
    jakarta.persistence.EntityManagerFactory factory;

    @Test
    @org.junit.jupiter.api.Tag("nt08")
    void thousandInvitationChecksUseBoundedQueries() throws Exception {
        var ids = java.util.stream.IntStream.range(0, 1000).mapToObj(i -> UUID.randomUUID()).toList();
        var stats = factory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
        boolean previous = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long start = stats.getPrepareStatementCount();
            var body = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
                    "companyId", company, "jobId", job, "jobLevel", "JUNIOR", "userIds", ids));
            mvc.perform(post(INVITABILITY).header("Authorization", hr()).header("X-Internal-Key", KEY)
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1000));
            long statements = stats.getPrepareStatementCount() - start;
            assertThat(statements).isBetween(1L, 10L);
            System.out.println("NT08 invitation checks: 1000, SQL statements: " + statements);
        } finally {
            stats.setStatisticsEnabled(previous);
        }
    }

    private static final String CREATE = "/internal/invitations";
    private static final String INVITABILITY = "/internal/invitations/invitability";
    private static final String KEY = "dev-internal-key";
    private static final String MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    private String hr() {
        return token(UUID.randomUUID(), Role.HR, company);
    }

    private String createBody(UUID jobId, UUID userId, String message, int matchScore) {
        return """
            {"jobId":"%s","userId":"%s","companyId":"%s","companyName":"Công ty A",
             "jobTitle":"Backend Developer Java","jobLevel":"JUNIOR","jobDeadline":"2030-06-30",
             "message":"%s","matchScore":%d,"invitedBy":"%s"}
            """.formatted(jobId, userId, company, message, matchScore, UUID.randomUUID());
    }

    private ResultActions create(UUID jobId, UUID userId, String message, int matchScore) throws Exception {
        return mvc.perform(post(CREATE).header("Authorization", hr()).header("X-Internal-Key", KEY)
            .contentType(MediaType.APPLICATION_JSON).content(createBody(jobId, userId, message, matchScore)));
    }

    private ResultActions create(UUID jobId, UUID userId) throws Exception {
        return create(jobId, userId, MESSAGE, 78);
    }

    private void block(UUID userId, UUID companyId) {
        jdbc.update("insert into recruitment.invitation_blocks(user_id, company_id, created_at) values (?,?,?)",
            userId, companyId, Timestamp.from(NOW));
    }

    private void pauseUntilDaysFromNow(UUID userId, int days) {
        jdbc.update("insert into recruitment.invitation_prefs(user_id, paused_until, updated_at) values (?,?,?)",
            userId, Timestamp.from(NOW.plus(days, ChronoUnit.DAYS)), Timestamp.from(NOW));
    }

    private void allowOnlyLevel(UUID userId, String level) {
        jdbc.update("insert into recruitment.invitation_prefs(user_id, paused_until, updated_at) values (?,null,?)",
            userId, Timestamp.from(NOW));
        jdbc.update("insert into recruitment.invitation_pref_levels(user_id, level) values (?,?)", userId, level);
    }

    private void existingInvitation(UUID jobId, UUID userId, InvitationStatus status, int daysAgo) {
        jdbc.update("""
            insert into recruitment.job_invitations
              (id, job_id, user_id, company_id, company_name, job_title, job_level, job_deadline,
               message, match_score, status, invited_by, created_at)
            values (?,?,?,?,'Công ty A','JD cũ','JUNIOR','2030-06-30',?,70,?,?,?)
            """, UUID.randomUUID(), jobId, userId, company, MESSAGE, status.name(), UUID.randomUUID(),
            Timestamp.from(NOW.minus(daysAgo, ChronoUnit.DAYS)));
    }

    /** Lời mời đã quá hạn nộp: vẫn SENT nhưng ứng viên không còn ứng tuyển được. */
    private void expiredInvitation(UUID jobId, UUID userId) {
        jdbc.update("""
            insert into recruitment.job_invitations
              (id, job_id, user_id, company_id, company_name, job_title, job_level, job_deadline,
               message, match_score, status, invited_by, created_at)
            values (?,?,?,?,'Công ty A','JD cũ','JUNIOR',?,?,70,'SENT',?,?)
            """, UUID.randomUUID(), jobId, userId, company, java.time.LocalDate.of(2029, 12, 31), MESSAGE,
            UUID.randomUUID(), Timestamp.from(NOW.minus(40, ChronoUnit.DAYS)));
    }

    private void saveApplication(UUID jobId, UUID userId) {
        jdbc.update("""
            insert into recruitment.applications
              (id, job_id, user_id, company_id, job_title, company_name, cv_id, cv_snapshot_url,
               cover_letter, status, created_at, updated_at)
            values (?,?,?,?,'Java Developer','Company A',?,'/cv',null,'SUBMITTED',?,?)
            """, UUID.randomUUID(), jobId, userId, company, UUID.randomUUID(),
            Timestamp.from(NOW), Timestamp.from(NOW));
    }

    private long rowCount(String table) {
        return jdbc.queryForObject("select count(*) from recruitment." + table, Long.class);
    }

    @Test
    void createsInvitationWithNotificationAndOutbox() throws Exception {
        create(job, user).andExpect(status().isCreated())
            .andExpect(jsonPath("$.invitationId").exists())
            .andExpect(jsonPath("$.status").value("SENT"));

        assertThat(rowCount("job_invitations")).isEqualTo(1);
        assertThat(rowCount("invitation_notification_outbox")).isEqualTo(1);

        Map<String, Object> note = jdbc.queryForMap("select * from recruitment.candidate_notifications");
        UUID invitationId = jdbc.queryForObject("select id from recruitment.job_invitations", UUID.class);
        assertThat(note.get("type")).isEqualTo("JOB_INVITATION");
        assertThat(note.get("href")).isEqualTo("/candidate/invitations");
        assertThat(note.get("event_key")).isEqualTo("invitation:" + invitationId);
        assertThat(note.get("application_id")).isNull();
        assertThat(note.get("invitation_id")).isEqualTo(invitationId);
        assertThat(note.get("user_id")).isEqualTo(user);
    }

    /** Lời nhắn của HR viết cho ứng viên đọc, nên nó phải tới được ứng viên qua thông báo trong web. */
    @Test
    void notificationCarriesCompanyNameAndHrMessage() throws Exception {
        create(job, user).andExpect(status().isCreated());

        Map<String, Object> note = jdbc.queryForMap("select * from recruitment.candidate_notifications");
        assertThat((String) note.get("body")).contains("Công ty A").contains(MESSAGE);
    }

    @Test
    void blockedCandidateIs409NotAccepting() throws Exception {
        block(user, company);
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_NOT_ACCEPTING"));
        assertThat(rowCount("job_invitations")).isZero();
    }

    @Test
    void pausedCandidateIs409NotAccepting() throws Exception {
        pauseUntilDaysFromNow(user, 30);
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_NOT_ACCEPTING"));
    }

    @Test
    void inboxFullIs409NotAccepting() throws Exception {
        for (int i = 0; i < 5; i++) {
            existingInvitation(UUID.randomUUID(), user, InvitationStatus.SENT, 40);
        }
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_NOT_ACCEPTING"));
    }

    @Test
    void cooldownIs409NotAccepting() throws Exception {
        existingInvitation(UUID.randomUUID(), user, InvitationStatus.SENT, 29);
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_NOT_ACCEPTING"));
    }

    @Test
    void levelMismatchIs409NotAccepting() throws Exception {
        allowOnlyLevel(user, "FRESHER");
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_NOT_ACCEPTING"));
    }

    /**
     * Điểm then chốt của thiết kế: năm lý do thuộc về ứng viên phải không phân biệt được từ phía HR.
     * Nếu phản hồi khác nhau dù chỉ một ký tự, HR suy ra được trạng thái riêng tư của ứng viên.
     */
    @Test
    void responseNeverRevealsWhichRule() throws Exception {
        UUID blocked = UUID.randomUUID();
        block(blocked, company);
        UUID paused = UUID.randomUUID();
        pauseUntilDaysFromNow(paused, 30);
        UUID wrongLevel = UUID.randomUUID();
        allowOnlyLevel(wrongLevel, "FRESHER");
        UUID full = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            existingInvitation(UUID.randomUUID(), full, InvitationStatus.SENT, 40);
        }
        UUID cooling = UUID.randomUUID();
        existingInvitation(UUID.randomUUID(), cooling, InvitationStatus.SENT, 29);

        String first = null;
        for (UUID candidate : List.of(blocked, paused, wrongLevel, full, cooling)) {
            MvcResult result = create(UUID.randomUUID(), candidate).andExpect(status().isConflict()).andReturn();
            String body = result.getResponse().getContentAsString();
            if (first == null) {
                first = body;
            } else {
                assertThat(body).isEqualTo(first);
            }
        }
        assertThat(first).contains("INVITE_NOT_ACCEPTING");
    }

    @Test
    void jobQuotaFullIs409QuotaFull() throws Exception {
        for (int i = 0; i < 30; i++) {
            existingInvitation(job, UUID.randomUUID(), InvitationStatus.SENT, 1);
        }
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_QUOTA_FULL"));
    }

    /** Lời mời bị từ chối không chiếm chỗ trong hạn mức của JD. */
    @Test
    void declinedInvitationsDoNotFillQuota() throws Exception {
        for (int i = 0; i < 30; i++) {
            existingInvitation(job, UUID.randomUUID(), InvitationStatus.DECLINED, 1);
        }
        create(job, user).andExpect(status().isCreated());
    }

    @Test
    void duplicateIs409Duplicate() throws Exception {
        existingInvitation(job, user, InvitationStatus.SENT, 1);
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_DUPLICATE"));
    }

    @Test
    void declinedSameJobCannotBeInvitedAgain() throws Exception {
        existingInvitation(job, user, InvitationStatus.DECLINED, 90);
        create(job, user).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_DUPLICATE"));
    }

    @Test
    void shortMessageIs409MessageLength() throws Exception {
        create(job, user, "Quá ngắn", 78).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_MESSAGE_LENGTH"));
    }

    @Test
    void lowMatchIs409LowMatch() throws Exception {
        create(job, user, MESSAGE, 49).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVITE_LOW_MATCH"));
    }

    @Test
    void concurrentCreateKeepsOneRow() throws Exception {
        Callable<Integer> call = () -> create(job, user).andReturn().getResponse().getStatus();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(call);
            var second = pool.submit(call);
            List<Integer> codes = List.of(first.get(), second.get());
            assertThat(codes).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(rowCount("job_invitations")).isEqualTo(1);
    }

    @Test
    void invitabilityMarksBlockedAndInvited() throws Exception {
        UUID blocked = UUID.randomUUID();
        block(blocked, company);
        UUID invited = UUID.randomUUID();
        existingInvitation(job, invited, InvitationStatus.SENT, 1);
        UUID free = UUID.randomUUID();

        mvc.perform(post(INVITABILITY).header("Authorization", hr()).header("X-Internal-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"companyId":"%s","jobId":"%s","jobLevel":"JUNIOR","userIds":["%s","%s","%s"]}
                    """.formatted(company, job, blocked, invited, free)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(3))
            .andExpect(jsonPath("$.items[?(@.userId=='" + blocked + "')].invitable").value(false))
            .andExpect(jsonPath("$.items[?(@.userId=='" + blocked + "')].reason").value("NOT_ACCEPTING"))
            .andExpect(jsonPath("$.items[?(@.userId=='" + invited + "')].reason").value("ALREADY_INVITED"))
            .andExpect(jsonPath("$.items[?(@.userId=='" + free + "')].invitable").value(true));
    }

    /**
     * Review #1: nguội 30 ngày chỉ áp cho lời mời CHƯA được trả lời (spec 5.2).
     * Ứng viên vừa hào hứng ứng tuyển mà bị báo "không nhận lời mời" suốt 30 ngày là sai hẳn.
     */
    @Test
    void appliedInvitationDoesNotStartCooldown() throws Exception {
        existingInvitation(UUID.randomUUID(), user, InvitationStatus.APPLIED, 5);

        create(job, user).andExpect(status().isCreated());
    }

    @Test
    void declinedInvitationOnAnotherJobDoesNotStartCooldown() throws Exception {
        existingInvitation(UUID.randomUUID(), user, InvitationStatus.DECLINED, 5);

        create(job, user).andExpect(status().isCreated());
    }

    /**
     * Review #2: lời mời quá hạn nộp không được chiếm chỗ vĩnh viễn trong hộp 5 lời mời.
     * Nếu không, ứng viên lờ 5 lời mời rồi để chúng hết hạn là bị khoá hẳn, không ai mời được nữa.
     */
    @Test
    void expiredInvitationsDoNotFillTheInbox() throws Exception {
        for (int i = 0; i < 5; i++) {
            expiredInvitation(UUID.randomUUID(), user);
        }

        create(job, user).andExpect(status().isCreated());
    }

    /** Review #8: lỗi ràng buộc khác không được báo nhầm thành "đã có lời mời". */
    @Test
    void matchScoreOutOfRangeIs400NotDuplicate() throws Exception {
        mvc.perform(post(CREATE).header("Authorization", hr()).header("X-Internal-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content(createBody(job, user, MESSAGE, 101)))
            .andExpect(status().isBadRequest());
    }

    /** Review #4: company cần biết ai đã nộp đơn mà không phải gọi một lần cho mỗi ứng viên. */
    @Test
    void invitabilityReportsAppliedWithoutExtraCalls() throws Exception {
        UUID applied = UUID.randomUUID();
        saveApplication(job, applied);
        UUID free = UUID.randomUUID();

        mvc.perform(post(INVITABILITY).header("Authorization", hr()).header("X-Internal-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"companyId":"%s","jobId":"%s","jobLevel":"JUNIOR","userIds":["%s","%s"]}
                    """.formatted(company, job, applied, free)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[?(@.userId=='" + applied + "')].applied").value(true))
            .andExpect(jsonPath("$.items[?(@.userId=='" + applied + "')].invitable").value(false))
            .andExpect(jsonPath("$.items[?(@.userId=='" + free + "')].applied").value(false));
    }

    /** Review #6: hạn mức của JD là chuyện của JD, nói thẳng được mà không lộ gì về ứng viên. */
    @Test
    void invitabilityReportsJobQuotaFull() throws Exception {
        for (int i = 0; i < 30; i++) {
            existingInvitation(job, UUID.randomUUID(), InvitationStatus.SENT, 1);
        }

        mvc.perform(post(INVITABILITY).header("Authorization", hr()).header("X-Internal-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"companyId":"%s","jobId":"%s","jobLevel":"JUNIOR","userIds":["%s"]}
                    """.formatted(company, job, user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quotaFull").value(true));
    }

    @Test
    void invitabilityQuotaNotFullBelowThreshold() throws Exception {
        existingInvitation(job, UUID.randomUUID(), InvitationStatus.SENT, 1);

        mvc.perform(post(INVITABILITY).header("Authorization", hr()).header("X-Internal-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"companyId":"%s","jobId":"%s","jobLevel":"JUNIOR","userIds":["%s"]}
                    """.formatted(company, job, user)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quotaFull").value(false));
    }

    @Test
    void wrongOrMissingKeyIs401() throws Exception {
        mvc.perform(post(CREATE).header("Authorization", hr()).header("X-Internal-Key", "wrong")
            .contentType(MediaType.APPLICATION_JSON).content(createBody(job, user, MESSAGE, 78)))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(CREATE).header("Authorization", hr())
            .contentType(MediaType.APPLICATION_JSON).content(createBody(job, user, MESSAGE, 78)))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void candidateTokenIs403() throws Exception {
        mvc.perform(post(CREATE).header("Authorization", candidate()).header("X-Internal-Key", KEY)
            .contentType(MediaType.APPLICATION_JSON).content(createBody(job, user, MESSAGE, 78)))
            .andExpect(status().isForbidden());
    }
}
