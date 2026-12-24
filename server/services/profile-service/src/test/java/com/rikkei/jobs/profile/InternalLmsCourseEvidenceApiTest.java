package com.rikkei.jobs.profile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import com.rikkei.jobs.profile.controller.InternalLmsCourseEvidenceController;
import com.rikkei.jobs.profile.dto.LmsCourseEvidenceRequest;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.SkillEvidence;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử mức HTTP cho endpoint nội bộ ghi bằng chứng khoá học LMS hoàn thành (DT-02).
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dt02_lms_course_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=lms-course-test",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalLmsCourseEvidenceApiTest {
    private static final String INTERNAL_KEY = "lms-course-test";
    private static final String SAMPLE_TITLE = "Khoá LMS: Java nâng cao";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired SkillRepository skills;
    @Autowired SkillEvidenceRepository evidences;
    @Autowired SkillProfileService service;

    private UUID javaSkillId() {
        return skills.findByCode("JAVA").orElseThrow().getId();
    }

    private String bearer(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }

    private static String path(UUID user) {
        return "/internal/profiles/" + user + "/lms-course-evidence";
    }

    private String validBody(String sourceRef, BigDecimal score) {
        return buildJson(sourceRef, javaSkillId(), SAMPLE_TITLE, score, BigDecimal.ONE, Instant.now());
    }

    private static String buildJson(String sourceRef, UUID skillId, String title,
                                    BigDecimal score, BigDecimal weight, Instant recordedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sourceRef", sourceRef);
        payload.put("skillId", skillId == null ? null : skillId.toString());
        payload.put("title", title);
        payload.put("score", score);
        payload.put("weight", weight);
        if (recordedAt != null) {
            payload.put("recordedAt", recordedAt.toString());
        }
        try {
            return JSON.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không tạo được JSON mẫu cho test", ex);
        }
    }

    @Test
    void missingInternalKey_returns401JsonAndWritesNothing() throws Exception {
        UUID user = UUID.randomUUID();
        String body = validBody("DT02:" + UUID.randomUUID(), BigDecimal.valueOf(80));

        mvc.perform(post(path(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").isNotEmpty())
            .andExpect(jsonPath("$.message").isNotEmpty());

        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test
    void wrongInternalKey_returns401JsonAndWritesNothing() throws Exception {
        UUID user = UUID.randomUUID();
        String body = validBody("DT02:" + UUID.randomUUID(), BigDecimal.valueOf(80));

        mvc.perform(post(path(user))
                .header("X-Internal-Key", "wrong-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").isNotEmpty())
            .andExpect(jsonPath("$.message").isNotEmpty());

        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test
    void noJwtWithValidKey_returns200() throws Exception {
        UUID user = UUID.randomUUID();
        String body = validBody("DT02:" + UUID.randomUUID(), BigDecimal.valueOf(80));

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());
    }

    @Test
    void candidateJwtWithValidKey_returns200() throws Exception {
        UUID user = UUID.randomUUID();
        String body = validBody("DT02:" + UUID.randomUUID(), BigDecimal.valueOf(80));

        mvc.perform(post(path(user))
                .header("Authorization", bearer(user, Role.CANDIDATE))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());
    }

    @Test
    void blankConfiguredKey_rejectsAnyHeaderAndWritesNothing() {
        UUID user = UUID.randomUUID();
        InternalLmsCourseEvidenceController unconfigured = new InternalLmsCourseEvidenceController(service, "");
        LmsCourseEvidenceRequest request = new LmsCourseEvidenceRequest(
            "DT02:" + UUID.randomUUID(), javaSkillId(), SAMPLE_TITLE,
            BigDecimal.valueOf(80), BigDecimal.ONE, Instant.now());

        for (String header : new String[]{"", "any-key", INTERNAL_KEY, null}) {
            ResponseEntity<?> response = unconfigured.writeLmsCourseEvidence(user, header, request);
            assertThat(response.getStatusCode().value()).isEqualTo(401);
            assertThat(response.getBody()).isInstanceOfSatisfying(ErrorResponse.class, err -> {
                assertThat(err.code()).isNotBlank();
                assertThat(err.message()).isNotBlank();
            });
        }

        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    static Stream<Arguments> invalidPayloads() {
        return Stream.of(
            Arguments.of("sourceRef không bắt đầu bằng DT02:",
                (Function<UUID, String>) skillId -> buildJson(
                    "LMS:" + UUID.randomUUID(), skillId, SAMPLE_TITLE,
                    BigDecimal.valueOf(80), BigDecimal.ONE, Instant.now())),
            Arguments.of("sourceRef rỗng",
                (Function<UUID, String>) skillId -> buildJson(
                    "", skillId, SAMPLE_TITLE,
                    BigDecimal.valueOf(80), BigDecimal.ONE, Instant.now())),
            Arguments.of("skillId không có trong danh mục",
                (Function<UUID, String>) ignored -> buildJson(
                    "DT02:" + UUID.randomUUID(), UUID.fromString("00000000-0000-0000-0000-000000000000"),
                    SAMPLE_TITLE, BigDecimal.valueOf(80), BigDecimal.ONE, Instant.now())),
            Arguments.of("score = -0.01",
                (Function<UUID, String>) skillId -> buildJson(
                    "DT02:" + UUID.randomUUID(), skillId, SAMPLE_TITLE,
                    new BigDecimal("-0.01"), BigDecimal.ONE, Instant.now())),
            Arguments.of("score = 100.01",
                (Function<UUID, String>) skillId -> buildJson(
                    "DT02:" + UUID.randomUUID(), skillId, SAMPLE_TITLE,
                    new BigDecimal("100.01"), BigDecimal.ONE, Instant.now())),
            Arguments.of("weight = 0",
                (Function<UUID, String>) skillId -> buildJson(
                    "DT02:" + UUID.randomUUID(), skillId, SAMPLE_TITLE,
                    BigDecimal.valueOf(80), BigDecimal.ZERO, Instant.now())),
            Arguments.of("weight = -1",
                (Function<UUID, String>) skillId -> buildJson(
                    "DT02:" + UUID.randomUUID(), skillId, SAMPLE_TITLE,
                    BigDecimal.valueOf(80), BigDecimal.valueOf(-1), Instant.now())),
            Arguments.of("title rỗng",
                (Function<UUID, String>) skillId -> buildJson(
                    "DT02:" + UUID.randomUUID(), skillId, "",
                    BigDecimal.valueOf(80), BigDecimal.ONE, Instant.now())),
            Arguments.of("thiếu recordedAt",
                (Function<UUID, String>) skillId -> buildJson(
                    "DT02:" + UUID.randomUUID(), skillId, SAMPLE_TITLE,
                    BigDecimal.valueOf(80), BigDecimal.ONE, null)),
            Arguments.of("thân không phải JSON hợp lệ",
                (Function<UUID, String>) ignored -> "{khong-phai-json")
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPayloads")
    void invalidPayload_returns400AndWritesNothing(String caseName, Function<UUID, String> payloadBuilder)
        throws Exception {
        UUID user = UUID.randomUUID();
        String body = payloadBuilder.apply(javaSkillId());

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest());

        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test
    void boundaryScoresZeroAndHundred_return200() throws Exception {
        UUID userZero = UUID.randomUUID();
        mvc.perform(post(path(userZero))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody("DT02:" + UUID.randomUUID(), BigDecimal.ZERO)))
            .andExpect(status().isOk());

        UUID userHundred = UUID.randomUUID();
        mvc.perform(post(path(userHundred))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody("DT02:" + UUID.randomUUID(), BigDecimal.valueOf(100))))
            .andExpect(status().isOk());
    }

    @Test
    void validRequest_writesVerifiedLmsEvidenceAndReturnsScore() throws Exception {
        UUID user = UUID.randomUUID();
        String sourceRef = "DT02:" + UUID.randomUUID();

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody(sourceRef, BigDecimal.valueOf(80))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sourceRef").value(sourceRef))
            .andExpect(jsonPath("$.verifiedScore").isNumber());

        assertThat(evidences.findAllByUserId(user)).singleElement().satisfies(e -> {
            assertThat(e.getSource()).isEqualTo(EvidenceSource.LMS);
            assertThat(e.isVerified()).isTrue();
            assertThat(e.getExternalRecordId()).isNull();
            assertThat(e.getSourceRef()).isEqualTo(sourceRef);
            assertThat(e.getScore().compareTo(BigDecimal.valueOf(80))).isZero();
            assertThat(e.getWeight().compareTo(BigDecimal.ONE)).isZero();
        });
    }

    @Test
    void duplicateSourceRef_isIdempotentAndPreservesId() throws Exception {
        UUID user = UUID.randomUUID();
        String sourceRef = "DT02:" + UUID.randomUUID();
        String body = validBody(sourceRef, BigDecimal.valueOf(80));

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());

        List<SkillEvidence> firstWrite = evidences.findAllByUserId(user);
        assertThat(firstWrite).hasSize(1);
        UUID firstId = firstWrite.getFirst().getId();

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());

        assertThat(evidences.findAllByUserId(user)).singleElement()
            .satisfies(e -> assertThat(e.getId()).isEqualTo(firstId));
    }

    @Test
    void duplicateSourceRefWithNewScore_updatesScoreInPlace() throws Exception {
        UUID user = UUID.randomUUID();
        String sourceRef = "DT02:" + UUID.randomUUID();

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody(sourceRef, BigDecimal.valueOf(80))))
            .andExpect(status().isOk());

        UUID firstId = evidences.findAllByUserId(user).getFirst().getId();

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody(sourceRef, BigDecimal.valueOf(90))))
            .andExpect(status().isOk());

        assertThat(evidences.findAllByUserId(user)).singleElement().satisfies(e -> {
            assertThat(e.getId()).isEqualTo(firstId);
            assertThat(e.getScore().compareTo(BigDecimal.valueOf(90))).isZero();
        });
    }

    @Test
    void distinctSourceRefsForSameSkill_createsTwoRows() throws Exception {
        UUID user = UUID.randomUUID();
        String firstRef = "DT02:" + UUID.randomUUID();
        String secondRef = "DT02:" + UUID.randomUUID();

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody(firstRef, BigDecimal.valueOf(80))))
            .andExpect(status().isOk());

        mvc.perform(post(path(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody(secondRef, BigDecimal.valueOf(85))))
            .andExpect(status().isOk());

        assertThat(evidences.findAllByUserId(user))
            .hasSize(2)
            .extracting(SkillEvidence::getSourceRef)
            .containsExactlyInAnyOrder(firstRef, secondRef);
    }
}
