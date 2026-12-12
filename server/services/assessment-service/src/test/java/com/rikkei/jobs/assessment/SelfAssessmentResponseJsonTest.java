package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentCreatedResponse;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse.SkillItem;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse.TargetInfo;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Kiểm thử tuần tự hoá JSON cho các DTO phản hồi tự đánh giá. */
class SelfAssessmentResponseJsonTest {

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Test
    void templateResponse_serializesIsDefaultKeyNullableFieldsAndSkills() throws Exception {
        UUID templateId = UUID.fromString("a1000000-0000-0000-0000-000000000002");
        UUID skillId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        SelfAssessmentTemplateResponse response = new SelfAssessmentTemplateResponse(
                templateId,
                "Khung mặc định",
                true,
                null,
                null,
                List.of(new SkillItem(skillId, "JAVA", "Java", "Lập trình Java cơ bản")));

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(response));

        assertThat(json.has("isDefault")).isTrue();
        assertThat(json.has("default")).isFalse();
        assertThat(json.get("isDefault").asBoolean()).isTrue();
        assertThat(json.get("templateId").asText()).isEqualTo(templateId.toString());
        assertThat(json.get("name").asText()).isEqualTo("Khung mặc định");
        assertThat(json.has("target")).isTrue();
        assertThat(json.get("target").isNull()).isTrue();
        assertThat(json.has("nextAllowedAt")).isTrue();
        assertThat(json.get("nextAllowedAt").isNull()).isTrue();
        assertThat(json.get("skills")).hasSize(1);
        assertThat(json.get("skills").get(0).get("skillId").asText()).isEqualTo(skillId.toString());
        assertThat(json.get("skills").get(0).get("code").asText()).isEqualTo("JAVA");
        assertThat(json.get("skills").get(0).get("name").asText()).isEqualTo("Java");
        assertThat(json.get("skills").get(0).get("description").asText()).isEqualTo("Lập trình Java cơ bản");
    }

    @Test
    void templateResponse_withTargetAndNextAllowedAt_serializesIso8601Instant() throws Exception {
        UUID templateId = UUID.fromString("a1000000-0000-0000-0000-000000000003");
        Instant nextAllowedAt = Instant.parse("2026-12-08T10:00:00Z");
        SelfAssessmentTemplateResponse response = new SelfAssessmentTemplateResponse(
                templateId,
                "Frontend ReactJS",
                false,
                new TargetInfo("POSITION", "Frontend ReactJS Fresher"),
                nextAllowedAt,
                List.of());

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(response));

        assertThat(json.has("isDefault")).isTrue();
        assertThat(json.has("default")).isFalse();
        assertThat(json.get("isDefault").asBoolean()).isFalse();
        assertThat(json.get("target").get("type").asText()).isEqualTo("POSITION");
        assertThat(json.get("target").get("name").asText()).isEqualTo("Frontend ReactJS Fresher");
        assertThat(json.get("nextAllowedAt").asText()).isEqualTo("2026-12-08T10:00:00Z");
    }

    @Test
    void createdResponse_serializesFourCamelCaseKeysWithIso8601Instants() throws Exception {
        UUID id = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID templateId = UUID.fromString("a1000000-0000-0000-0000-000000000002");
        Instant submittedAt = Instant.parse("2026-12-08T10:00:00Z");
        Instant nextAllowedAt = Instant.parse("2026-12-15T10:00:00Z");
        SelfAssessmentCreatedResponse response = new SelfAssessmentCreatedResponse(
                id, templateId, submittedAt, nextAllowedAt);

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(response));

        assertThat(json.size()).isEqualTo(4);
        assertThat(json.get("id").asText()).isEqualTo(id.toString());
        assertThat(json.get("templateId").asText()).isEqualTo(templateId.toString());
        assertThat(json.get("submittedAt").asText()).isEqualTo("2026-12-08T10:00:00Z");
        assertThat(json.get("nextAllowedAt").asText()).isEqualTo("2026-12-15T10:00:00Z");
    }
}
