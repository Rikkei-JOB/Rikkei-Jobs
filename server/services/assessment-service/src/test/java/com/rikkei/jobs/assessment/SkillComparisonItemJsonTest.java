package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.dto.response.ComparisonFlag;
import com.rikkei.jobs.assessment.dto.response.SkillComparisonItem;
import com.rikkei.jobs.assessment.dto.response.SkillComparisonItem.SkillRef;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Kiểm thử tuần tự hoá JSON cho DTO một dòng so sánh kỹ năng. */
class SkillComparisonItemJsonTest {

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
    }

    @Test
    void fullItem_serializesSkillScoresAndFlagAsString() throws Exception {
        UUID skillId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        SkillComparisonItem item = new SkillComparisonItem(
                new SkillRef(skillId, "JAVA", "Java"),
                BigDecimal.valueOf(60),
                BigDecimal.valueOf(90),
                BigDecimal.valueOf(30),
                ComparisonFlag.OVER);

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(item));

        assertThat(json.size()).isEqualTo(5);
        assertThat(json.get("skill").get("id").asText()).isEqualTo(skillId.toString());
        assertThat(json.get("skill").get("code").asText()).isEqualTo("JAVA");
        assertThat(json.get("skill").get("name").asText()).isEqualTo("Java");
        assertThat(json.get("measured").isNumber()).isTrue();
        assertThat(json.get("measured").decimalValue()).isEqualByComparingTo("60");
        assertThat(json.get("self").isNumber()).isTrue();
        assertThat(json.get("self").decimalValue()).isEqualByComparingTo("90");
        assertThat(json.get("gap").isNumber()).isTrue();
        assertThat(json.get("gap").decimalValue()).isEqualByComparingTo("30");
        assertThat(json.get("flag").isTextual()).isTrue();
        assertThat(json.get("flag").asText()).isEqualTo("OVER");
    }

    @Test
    void itemWithoutMeasuredScore_keepsNullKeysInJson() throws Exception {
        UUID skillId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        SkillComparisonItem item = new SkillComparisonItem(
                new SkillRef(skillId, "REACT", "ReactJS"),
                null,
                BigDecimal.valueOf(75),
                null,
                null);

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(item));

        assertThat(json.size()).isEqualTo(5);
        assertThat(json.get("skill").get("id").asText()).isEqualTo(skillId.toString());
        assertThat(json.get("skill").get("code").asText()).isEqualTo("REACT");
        assertThat(json.get("skill").get("name").asText()).isEqualTo("ReactJS");
        assertThat(json.has("measured")).isTrue();
        assertThat(json.get("measured").isNull()).isTrue();
        assertThat(json.get("self").isNumber()).isTrue();
        assertThat(json.get("self").decimalValue()).isEqualByComparingTo("75");
        assertThat(json.has("gap")).isTrue();
        assertThat(json.get("gap").isNull()).isTrue();
        assertThat(json.has("flag")).isTrue();
        assertThat(json.get("flag").isNull()).isTrue();
    }

    @Test
    void bigDecimalScores_serializeAsJsonNumbersNotStrings() throws Exception {
        UUID skillId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        SkillComparisonItem item = new SkillComparisonItem(
                new SkillRef(skillId, "SQL", "SQL"),
                new BigDecimal("82.000000"),
                new BigDecimal("97.000001"),
                new BigDecimal("15.000001"),
                ComparisonFlag.OVER);

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(item));

        assertThat(json.get("measured").isNumber()).isTrue();
        assertThat(json.get("measured").isTextual()).isFalse();
        assertThat(json.get("measured").decimalValue().compareTo(BigDecimal.valueOf(82))).isZero();
        assertThat(json.get("self").isNumber()).isTrue();
        assertThat(json.get("self").isTextual()).isFalse();
        assertThat(json.get("self").decimalValue().compareTo(new BigDecimal("97.000001"))).isZero();
        assertThat(json.get("gap").isNumber()).isTrue();
        assertThat(json.get("gap").isTextual()).isFalse();
        assertThat(json.get("gap").decimalValue().compareTo(new BigDecimal("15.000001"))).isZero();
    }
}
