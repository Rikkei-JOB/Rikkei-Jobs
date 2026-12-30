package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * DG-04: danh sách việc cần đánh giá, mở, hủy phiếu và tóm tắt ứng viên, với các service ngoài giả lập qua HTTP.
 * Chạy trên PostgreSQL thật vì các ca tranh chấp dựa vào khóa dòng.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:tc:postgresql:16-alpine:///evaluation_tasks",
    "spring.datasource.username=test",
    "spring.datasource.password=test",
    "app.internal.service-key=tasks-key",
    "app.evaluation.internal-key=tasks-key",
    "app.evaluation.pm-service-key=tasks-pm-key"
})
@AutoConfigureMockMvc
class EvaluationTaskApiTest {
    private static final UUID MENTOR1 = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID MENTOR2 = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID CANDIDATE1 = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID CANDIDATE2 = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID ROUND1 = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID ROUND2 = UUID.fromString("30000000-0000-0000-0000-000000000002");
    private static final String TEMPLATE = "a1000000-0000-0000-0000-000000000001";
    private static final String JAVA = "b1000000-0000-0000-0000-000000000001";
    private static final Map<UUID, String> USERS = Map.of(MENTOR1, "mentor1@example.test", MENTOR2, "mentor2@example.test",
            CANDIDATE1, "an@example.test", CANDIDATE2, "binh@example.test");
    private static final AtomicBoolean ASSIGNED = new AtomicBoolean(true);
    /** Số lần ghi bằng chứng kỹ năng sang profile-service. */
    private static final AtomicInteger EVIDENCE_PUSHES = new AtomicInteger();
    private static final HttpServer UPSTREAM = upstream();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtUtils jwt;

    @DynamicPropertySource
    static void upstreamUrls(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + UPSTREAM.getAddress().getPort();
        registry.add("app.identity.base-url", () -> url);
        registry.add("app.profile.base-url", () -> url);
        registry.add("app.recruitment.base-url", () -> url);
        registry.add("app.evaluation.pm-base-url", () -> url);
    }

    @AfterAll
    static void stopUpstream() {
        UPSTREAM.stop(0);
    }

    @BeforeEach
    void clean() {
        ASSIGNED.set(true);
        EVIDENCE_PUSHES.set(0);
        jdbc.update("delete from assessment.evaluation_task_cancellations");
        jdbc.update("delete from assessment.evaluation_links");
        jdbc.update("delete from assessment.legacy_internship_evaluation_duplicates");
        jdbc.update("delete from assessment.evaluations");
        jdbc.update("delete from assessment.internship_batch_links");
        jdbc.update("insert into assessment.internship_batch_links(evaluation_batch_id,pm_batch_id,template_id) values(?,'B-09',?)",
                UUID.randomUUID(), UUID.fromString(TEMPLATE));
    }

    @Test
    void eachMentorSeesOnlyOwnInterns() throws Exception {
        list(MENTOR1, "INTERNSHIP", null).andExpect(jsonPath("$.items", hasSize(2))).andExpect(jsonPath("$.remaining").value(2))
                .andExpect(jsonPath("$.items[0].candidateName").value("an"))
                .andExpect(jsonPath("$.items[0].dueAt").value("2026-11-06T16:59:59Z"))
                .andExpect(jsonPath("$.items[0].templateId").value(TEMPLATE));
        list(MENTOR2, "INTERNSHIP", null).andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].userId").value(CANDIDATE2.toString()));
        list(MENTOR1, "INTERNSHIP", "B-12").andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].batchId").value("B-12"));

        openInternship(MENTOR1, CANDIDATE2, "B-09", null).andExpect(status().isNotFound());
        mvc.perform(get("/mentor/evaluation-tasks").param("context", "INTERNSHIP")
                .header("Authorization", bearer(CANDIDATE1, Role.CANDIDATE))).andExpect(status().isForbidden());
    }

    @Test
    void statusAndRemainingFollowTheForm() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null).andExpect(status().isOk()));
        assertThat(id(openInternship(MENTOR1, CANDIDATE1, "B-09", null))).isEqualTo(id);
        list(MENTOR1, "INTERNSHIP", "B-09").andExpect(jsonPath("$.items[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.items[0].evaluationId").value(id)).andExpect(jsonPath("$.remaining").value(1));

        var scores = fullScores();
        save(id, scores).andExpect(status().isOk());
        submit(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        save(id, scores).andExpect(status().isConflict());

        list(MENTOR1, "INTERNSHIP", null).andExpect(jsonPath("$.items", hasSize(2))).andExpect(jsonPath("$.remaining").value(1))
                .andExpect(jsonPath("$.items[0].status").value("TODO"))
                .andExpect(jsonPath("$.items[1].status").value("SUBMITTED"));
    }

    @Test
    void commentWithoutScoreIsKeptInDraftButCannotBeSubmitted() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
        Map<String, Object> commentOnly = new HashMap<>();
        commentOnly.put("criterionId", JAVA);
        commentOnly.put("score", null);
        commentOnly.put("comment", "Cần xem thêm");
        save(id, List.of(commentOnly)).andExpect(status().isOk());
        mvc.perform(get("/evaluations/{id}", id).header("Authorization", bearer(MENTOR1, Role.MENTOR)))
                .andExpect(jsonPath("$.scores[0].comment").value("Cần xem thêm"))
                .andExpect(jsonPath("$.scores[0].score").isEmpty());
        submit(id).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors['scores." + JAVA + "']").exists());
    }

    @Test
    void unmappedBatchNeedsAChosenTemplate() throws Exception {
        list(MENTOR1, "INTERNSHIP", "B-12").andExpect(jsonPath("$.items[0].templateId").isEmpty());
        openInternship(MENTOR1, CANDIDATE1, "B-12", null).andExpect(status().isBadRequest());
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-12", TEMPLATE).andExpect(status().isOk()));
        list(MENTOR1, "INTERNSHIP", "B-12").andExpect(jsonPath("$.items[0].evaluationId").value(id));
        assertThat(jdbc.queryForObject(
                "select template_id from assessment.internship_batch_links where pm_batch_id = 'B-12'", UUID.class))
                .isNull();
        save(id, fullScores()).andExpect(status().isOk());
        submit(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    void openingAndSubmittingRequireCurrentPmAssignment() throws Exception {
        ASSIGNED.set(false);
        openInternship(MENTOR1, CANDIDATE1, "B-12", TEMPLATE)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EVALUATION_ASSIGNMENT_MISMATCH"));
        ASSIGNED.set(true);
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-12", TEMPLATE).andExpect(status().isOk()));
        save(id, fullScores()).andExpect(status().isOk());
        ASSIGNED.set(false);
        submit(id).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EVALUATION_ASSIGNMENT_MISMATCH"));
        mvc.perform(get("/evaluations/{id}", id).header("Authorization", bearer(MENTOR1, Role.MENTOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void mentorsCannotListOrOpenInterviewTasks() throws Exception {
        mvc.perform(get("/mentor/evaluation-tasks").param("context", "INTERVIEW")
                .header("Authorization", bearer(MENTOR1, Role.MENTOR))).andExpect(status().isForbidden());
        open(MENTOR1, Map.of("context", "INTERVIEW", "interviewRoundId", ROUND1)).andExpect(status().isForbidden());
    }

    @Test
    void cannotAccessLegacyInterviewEvaluationDirectly() throws Exception {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            insert into assessment.evaluations(id, template_id, user_id, mentor_id, context,
                interview_round_id, status, created_at, updated_at)
            values (?, ?, ?, ?, 'INTERVIEW', ?, 'DRAFT', current_timestamp, current_timestamp)
            """, id, UUID.fromString("a1000000-0000-0000-0000-000000000002"), CANDIDATE1, MENTOR1, ROUND1);
        String mentor = bearer(MENTOR1, Role.MENTOR);
        mvc.perform(get("/evaluations/{id}", id).header("Authorization", mentor)).andExpect(status().isNotFound());
        mvc.perform(get("/evaluations/{id}/candidate", id).header("Authorization", mentor)).andExpect(status().isNotFound());
        save(id.toString(), List.of()).andExpect(status().isNotFound());
        submit(id.toString()).andExpect(status().isNotFound());
        mvc.perform(get("/evaluations/{id}", id).header("Authorization", bearer(MENTOR2, Role.STAFF)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void concurrentOpensOfOneInternshipShareOneForm() throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> id(openInternship(MENTOR1, CANDIDATE1, "B-09", null).andExpect(status().isOk())));
            var second = workers.submit(() -> id(openInternship(MENTOR1, CANDIDATE1, "B-09", null).andExpect(status().isOk())));
            assertThat(first.get()).isEqualTo(second.get());
        }
        assertThat(jdbc.queryForObject("select count(*) from assessment.evaluations", Integer.class)).isEqualTo(1);
    }

    @Test
    void candidateSummaryIsOnlyForTheFormOwner() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
        mvc.perform(get("/evaluations/{id}/candidate", id).header("Authorization", bearer(MENTOR1, Role.MENTOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.candidateName").value("an"))
                .andExpect(jsonPath("$.skills[0].code").value("JAVA"))
                .andExpect(jsonPath("$.internship.batchId").value("B-09"));
        mvc.perform(get("/evaluations/{id}/candidate", id).header("Authorization", bearer(MENTOR2, Role.MENTOR)))
                .andExpect(status().isNotFound());
    }

    @Test
    void discardingADraftDeletesItAndStartsOverFromAnEmptyForm() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-12", TEMPLATE));
        save(id, fullScores()).andExpect(status().isOk());
        // Phiếu từng mở bằng link lms-pm và là phiếu chuẩn của một bản trùng cũ vẫn xóa được.
        UUID batch = batchOf("B-12");
        UUID link = UUID.randomUUID();
        jdbc.update("""
                insert into assessment.evaluation_links(id,token_hash,mentor_email,user_id,batch_id,evaluation_id,expires_at)
                values (?,?,'mentor1@example.test',?,?,?,current_timestamp)
                """, link, "a".repeat(64), CANDIDATE1, batch, UUID.fromString(id));
        UUID duplicate = UUID.randomUUID();
        jdbc.update("""
                insert into assessment.evaluations(id,template_id,user_id,mentor_id,context,status,created_at,updated_at)
                values (?,?,?,?,'INTERNSHIP','DRAFT',current_timestamp,current_timestamp)
                """, duplicate, UUID.fromString(TEMPLATE), CANDIDATE1, MENTOR1);
        jdbc.update("insert into assessment.legacy_internship_evaluation_duplicates values (?,?,?)",
                duplicate, batch, UUID.fromString(id));

        discard(MENTOR1, id).andExpect(status().isNoContent());

        assertThat(count("evaluation_scores")).isZero();
        assertThat(count("evaluation_links")).isEqualTo(1);
        assertThat(count("legacy_internship_evaluation_duplicates")).isEqualTo(1);
        list(MENTOR1, "INTERNSHIP", "B-12").andExpect(jsonPath("$.items[0].status").value("TODO"))
                .andExpect(jsonPath("$.items[0].evaluationId").isEmpty())
                .andExpect(jsonPath("$.items[0].templateId").isEmpty())
                .andExpect(jsonPath("$.items[0].dueAt").value("2027-01-06T16:59:59Z"))
                .andExpect(jsonPath("$.remaining").value(1));
        save(id, fullScores()).andExpect(status().isNotFound());
        discard(MENTOR1, id).andExpect(status().isNotFound());

        openInternship(MENTOR1, CANDIDATE1, "B-12", "a1000000-0000-0000-0000-000000000003").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.scores", hasSize(0)))
                .andExpect(jsonPath("$.overallComment").isEmpty());
        assertThat(EVIDENCE_PUSHES).hasValue(0);
    }

    @Test
    void cancellingATaskWithoutFormOrTemplateIsFinal() throws Exception {
        cancel(MENTOR1, CANDIDATE1, "B-12", "  Thực tập sinh nghỉ giữa đợt  ").andExpect(status().isNoContent());

        assertThat(count("evaluations")).isZero();
        list(MENTOR1, "INTERNSHIP", null).andExpect(jsonPath("$.items", hasSize(2))).andExpect(jsonPath("$.remaining").value(1))
                .andExpect(jsonPath("$.items[1].status").value("CANCELLED"))
                .andExpect(jsonPath("$.items[1].evaluationId").isEmpty())
                .andExpect(jsonPath("$.items[1].cancelReason").value("Thực tập sinh nghỉ giữa đợt"))
                .andExpect(jsonPath("$.items[1].cancelledAt").isNotEmpty());
        assertThat(jdbc.queryForObject("select cancelled_by from assessment.evaluation_task_cancellations", UUID.class))
                .isEqualTo(MENTOR1);

        openInternship(MENTOR1, CANDIDATE1, "B-12", TEMPLATE).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVALUATION_CANCELLED"));
        cancel(MENTOR1, CANDIDATE1, "B-12", "Lần hai").andExpect(status().isConflict());
        // Gọi thẳng API tạo phiếu với đợt đã có mẫu cũng không tạo lại được.
        jdbc.update("update assessment.internship_batch_links set template_id=? where pm_batch_id='B-12'", UUID.fromString(TEMPLATE));
        create(batchOf("B-12")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVALUATION_CANCELLED"));
        assertThat(count("evaluations")).isZero();
    }

    @Test
    void cancellingAnOverdueDraftKeepsItsContentReadOnly() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
        save(id, fullScores()).andExpect(status().isOk());
        jdbc.update("update assessment.evaluations set overall_comment='Nhận xét cũ'");

        cancel(MENTOR1, CANDIDATE1, "B-09", "Đổi mentor").andExpect(status().isNoContent());

        mvc.perform(get("/evaluations/{id}", id).header("Authorization", bearer(MENTOR1, Role.MENTOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.overallComment").value("Nhận xét cũ")).andExpect(jsonPath("$.scores", hasSize(5)));
        list(MENTOR1, "INTERNSHIP", "B-09").andExpect(jsonPath("$.remaining").value(0))
                .andExpect(jsonPath("$.items[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.items[0].evaluationId").value(id));
        for (ResultActions attempt : List.of(save(id, List.of()), submit(id), discard(MENTOR1, id), create(batchOf("B-09")),
                openInternship(MENTOR1, CANDIDATE1, "B-09", null), cancel(MENTOR1, CANDIDATE1, "B-09", "Lần hai"))) {
            attempt.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVALUATION_CANCELLED"));
        }
        assertThat(count("evaluation_scores")).isEqualTo(5);
        assertThat(EVIDENCE_PUSHES).hasValue(0);
        mvc.perform(get("/profiles/{id}/evaluations", CANDIDATE1).header("Authorization", bearer(CANDIDATE1, Role.CANDIDATE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void submittedFormsCannotBeDiscardedOrCancelled() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
        save(id, fullScores()).andExpect(status().isOk());
        submit(id).andExpect(status().isOk());
        discard(MENTOR1, id).andExpect(status().isConflict());
        cancel(MENTOR1, CANDIDATE1, "B-09", "Nhầm").andExpect(status().isConflict());
        list(MENTOR1, "INTERNSHIP", "B-09").andExpect(jsonPath("$.items[0].status").value("SUBMITTED"));
        assertThat(count("evaluation_task_cancellations")).isZero();
    }

    @Test
    void onlyTheAssignedMentorCanDiscardOrCancel() throws Exception {
        String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
        discard(MENTOR2, id).andExpect(status().isNotFound());
        cancel(MENTOR2, CANDIDATE1, "B-09", "Không phải của tôi").andExpect(status().isNotFound());
        mvc.perform(delete("/evaluations/{id}", id).header("Authorization", bearer(CANDIDATE1, Role.CANDIDATE)))
                .andExpect(status().isForbidden());
        cancelAs(bearer(CANDIDATE1, Role.CANDIDATE), "INTERNSHIP", CANDIDATE1, "B-09", "Tự hủy").andExpect(status().isForbidden());
        cancelAs(bearer(MENTOR1, Role.MENTOR), "INTERVIEW", CANDIDATE1, "B-09", "Phỏng vấn").andExpect(status().isForbidden());

        ASSIGNED.set(false);
        discard(MENTOR1, id).andExpect(status().isForbidden());
        cancel(MENTOR1, CANDIDATE1, "B-09", "Hết phân công").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EVALUATION_ASSIGNMENT_MISMATCH"));
        list(MENTOR1, "INTERNSHIP", "B-09").andExpect(jsonPath("$.items[0].status").value("DRAFT"));
    }

    @Test
    void cancelReasonIsRequiredAndLimited() throws Exception {
        for (String reason : new String[] {null, "", "   \n\t ", "\u3000", "x".repeat(501)}) {
            cancel(MENTOR1, CANDIDATE1, "B-09", reason).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").exists());
        }
        assertThat(count("evaluation_task_cancellations")).isZero();
        cancel(MENTOR1, CANDIDATE1, "B-09", "x".repeat(500)).andExpect(status().isNoContent());
    }

    @Test
    void concurrentSubmitAndCancelHaveExactlyOneWinner() throws Exception {
        for (int round = 0; round < 8; round++) {
            clean();
            String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
            save(id, fullScores()).andExpect(status().isOk());
            var statuses = race(() -> submit(id), () -> cancel(MENTOR1, CANDIDATE1, "B-09", "Tranh chấp"));
            boolean submitted = statuses.get(0) == 200;
            assertThat(statuses).isEqualTo(submitted ? List.of(200, 409) : List.of(409, 204));
            assertThat(jdbc.queryForObject("select status from assessment.evaluations", String.class))
                    .isEqualTo(submitted ? "SUBMITTED" : "CANCELLED");
            assertThat(count("evaluation_task_cancellations")).isEqualTo(submitted ? 0 : 1);
            assertThat(EVIDENCE_PUSHES).hasValue(submitted ? 1 : 0);
        }
    }

    @Test
    void concurrentOpenAndCancelNeverLeaveALiveDraft() throws Exception {
        for (int round = 0; round < 8; round++) {
            clean();
            var statuses = race(() -> openInternship(MENTOR1, CANDIDATE1, "B-09", null),
                    () -> cancel(MENTOR1, CANDIDATE1, "B-09", "Tranh chấp"));
            assertThat(statuses.get(0)).isIn(200, 409);
            assertThat(statuses.get(1)).isEqualTo(204);
            assertThat(jdbc.queryForObject("select count(*) from assessment.evaluations where status='DRAFT'", Integer.class)).isZero();
        }
    }

    @Test
    void concurrentSaveAndDiscardNeverRestoreTheDraft() throws Exception {
        for (int round = 0; round < 8; round++) {
            clean();
            String id = id(openInternship(MENTOR1, CANDIDATE1, "B-09", null));
            var statuses = race(() -> save(id, fullScores()), () -> discard(MENTOR1, id));
            assertThat(statuses.get(0)).isIn(200, 404);
            assertThat(statuses.get(1)).isEqualTo(204);
            assertThat(count("evaluations")).isZero();
            assertThat(count("evaluation_scores")).isZero();
        }
    }

    private interface Call {
        ResultActions run() throws Exception;
    }

    /** Chạy hai yêu cầu cùng lúc, trả mã HTTP theo thứ tự truyền vào. */
    private static List<Integer> race(Call first, Call second) throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            var a = workers.submit(() -> first.run().andReturn().getResponse().getStatus());
            var b = workers.submit(() -> second.run().andReturn().getResponse().getStatus());
            return List.of(a.get(), b.get());
        }
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from assessment." + table, Integer.class);
    }

    private UUID batchOf(String pmCode) {
        return jdbc.queryForObject("select evaluation_batch_id from assessment.internship_batch_links where pm_batch_id=?",
                UUID.class, pmCode);
    }

    private ResultActions create(UUID batch) throws Exception {
        return mvc.perform(post("/evaluations").header("Authorization", bearer(MENTOR1, Role.MENTOR))
                .contentType("application/json").content(json.writeValueAsString(Map.of(
                        "templateId", TEMPLATE, "userId", CANDIDATE1, "batchId", batch, "context", "INTERNSHIP"))));
    }

    private ResultActions discard(UUID mentor, String id) throws Exception {
        return mvc.perform(delete("/evaluations/{id}", id).header("Authorization", bearer(mentor, Role.MENTOR)));
    }

    private ResultActions cancel(UUID mentor, UUID user, String batch, String reason) throws Exception {
        return cancelAs(bearer(mentor, Role.MENTOR), "INTERNSHIP", user, batch, reason);
    }

    private ResultActions cancelAs(String authorization, String context, UUID user, String batch, String reason) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("context", context, "userId", user, "batchId", batch));
        body.put("reason", reason);
        return mvc.perform(post("/mentor/evaluation-tasks/cancel").header("Authorization", authorization)
                .contentType("application/json").content(json.writeValueAsString(body)));
    }

    private ResultActions list(UUID mentor, String context, String batch) throws Exception {
        var request = get("/mentor/evaluation-tasks").param("context", context)
                .header("Authorization", bearer(mentor, Role.MENTOR));
        if (batch != null) {
            request.param("batchId", batch);
        }
        return mvc.perform(request).andExpect(status().isOk());
    }

    private ResultActions openInternship(UUID mentor, UUID user, String batch, String template) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("context", "INTERNSHIP", "userId", user, "batchId", batch));
        if (template != null) {
            body.put("templateId", template);
        }
        return open(mentor, body);
    }

    private ResultActions open(UUID mentor, Map<String, Object> body) throws Exception {
        return mvc.perform(post("/mentor/evaluation-tasks").header("Authorization", bearer(mentor, Role.MENTOR))
                .contentType("application/json").content(json.writeValueAsString(body)));
    }

    private static List<Map<String, Object>> fullScores() {
        List<Map<String, Object>> scores = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            scores.add(Map.of("criterionId", JAVA.substring(0, JAVA.length() - 1) + i, "score", 80));
        }
        return scores;

    }

    private ResultActions save(String id, List<Map<String, Object>> scores) throws Exception {
        return mvc.perform(put("/evaluations/{id}", id).header("Authorization", bearer(MENTOR1, Role.MENTOR))
                .contentType("application/json").content(json.writeValueAsString(Map.of("scores", scores))));
    }

    private ResultActions submit(String id) throws Exception {
        return mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", bearer(MENTOR1, Role.MENTOR)));
    }

    private String id(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private String bearer(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }

    private static HttpServer upstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            ObjectMapper json = new ObjectMapper();
            JwtSubjects subjects = new JwtSubjects(json);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                JsonNode body = json.readTree(exchange.getRequestBody().readAllBytes());
                Object reply = null;
                if (path.startsWith("/pm/students/")
                        && "tasks-pm-key".equals(exchange.getRequestHeaders().getFirst("X-Service-Key"))) {
                    reply = !ASSIGNED.get() ? List.of() : switch (path) {
                        case "/pm/students/lms-an/internships" -> List.of(
                                Map.of("batchId", "B-09", "mentorEmail", USERS.get(MENTOR1)),
                                Map.of("batchId", "B-12", "mentorEmail", USERS.get(MENTOR1)));
                        case "/pm/students/lms-binh/internships" ->
                                List.of(Map.of("batchId", "B-09", "mentorEmail", USERS.get(MENTOR2)));
                        default -> null;
                    };
                } else if (!"tasks-key".equals(exchange.getRequestHeaders().getFirst("X-Internal-Key"))) {
                    reply = null;
                } else if (path.equals("/internal/users/" + CANDIDATE1 + "/lms-identity")) {
                    reply = Map.of("userId", CANDIDATE1, "lmsUserId", "lms-an");
                } else if (path.equals("/internal/users/" + CANDIDATE2 + "/lms-identity")) {
                    reply = Map.of("userId", CANDIDATE2, "lmsUserId", "lms-binh");
                } else if (path.equals("/internal/evaluation-identities/mentor/" + MENTOR1)) {
                    reply = Map.of("email", USERS.get(MENTOR1));
                } else if (path.equals("/internal/evaluation-identities/mentor/" + MENTOR2)) {
                    reply = Map.of("email", USERS.get(MENTOR2));
                } else if (path.equals("/internal/users/lookup")) {
                    List<Map<String, Object>> users = new ArrayList<>();
                    body.get("userIds").forEach(node -> {
                        UUID id = UUID.fromString(node.asText());
                        String email = USERS.get(id);
                        users.add(Map.of("userId", id, "email", email, "fullName", email.substring(0, email.indexOf('@'))));
                    });
                    reply = users;
                } else if (path.equals("/internal/mentor-internships")) {
                    reply = "mentor1@example.test".equals(body.get("mentorEmail").asText())
                            ? List.of(internship(CANDIDATE1, "B-09", "2026-10-30"), internship(CANDIDATE1, "B-12", "2026-12-30"))
                            : List.of(internship(CANDIDATE2, "B-09", "2026-10-30"));
                } else if (path.equals("/internal/mentor-rounds")) {
                    boolean first = MENTOR1.equals(subjects.of(exchange.getRequestHeaders().getFirst("Authorization")));
                    reply = List.of(Map.of("roundId", first ? ROUND1 : ROUND2, "userId", CANDIDATE1, "roundNo", 1,
                            "roundName", "Kỹ thuật", "jobTitle", "Java", "companyName", "Công ty A",
                            // 00:30 ngày 25/11 giờ Việt Nam, còn là 24/11 theo UTC.
                            "scheduledAt", "2026-11-24T17:30:00Z"));
                } else if (path.endsWith("/evaluation-summary")) {
                    reply = Map.of("skills", List.of(Map.of("code", "JAVA", "name", "Java", "score", 80, "level", "GOOD")),
                            "internship", Map.of("batchId", exchange.getRequestURI().getQuery().replace("batchId=", ""),
                                    "taskCount", 0, "tasks", List.of()));
                } else if (path.endsWith("/mentor-skills")) {
                    EVIDENCE_PUSHES.incrementAndGet();
                    reply = Map.of("recordCount", body.get("records").size());
                }
                byte[] bytes = json.writeValueAsString(reply == null ? Map.of() : reply).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(reply == null ? 404 : 200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Map<String, Object> internship(UUID user, String batch, String end) {
        return Map.of("userId", user, "batchId", batch, "batchName", "Đợt " + batch, "topicName", "Đề tài", "endDate", end);
    }

    /** Đọc userId từ payload JWT; upstream giả lập không cần kiểm chữ ký. */
    private record JwtSubjects(ObjectMapper json) {
        UUID of(String authorization) throws java.io.IOException {
            JsonNode payload = json.readTree(java.util.Base64.getUrlDecoder().decode(authorization.substring(7).split("\\.")[1]));
            for (JsonNode value : payload) {
                if (value.isTextual() && USERS.keySet().stream().anyMatch(id -> id.toString().equals(value.asText()))) {
                    return UUID.fromString(value.asText());
                }
            }
            throw new IllegalStateException("JWT không có userId");
        }
    }
}
