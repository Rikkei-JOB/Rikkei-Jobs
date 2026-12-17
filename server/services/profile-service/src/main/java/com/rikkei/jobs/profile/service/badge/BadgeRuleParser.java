package com.rikkei.jobs.profile.service.badge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;

/**
 * Bộ phân tích chuỗi JSON của cột {@code badges.rule} thành {@link BadgeRule} (DG-03).
 * Quy tắc hỏng hoặc chưa hỗ trợ sẽ trả về {@link Optional#empty()} và ghi cảnh báo, không ném ngoại lệ.
 */
@Component
public class BadgeRuleParser {

    private static final Logger log = LoggerFactory.getLogger(BadgeRuleParser.class);

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private static final String TYPE_SKILL_SCORE = "SKILL_SCORE";
    private static final String TYPE_INTERNSHIP_FINAL_SCORE = "INTERNSHIP_FINAL_SCORE";
    private static final BigDecimal MAX_SKILL_SCORE = new BigDecimal("100");
    private static final BigDecimal MAX_INTERNSHIP_SCORE = new BigDecimal("10");
    private static final int DEFAULT_MIN_SOURCES = 1;

    public Optional<BadgeRule> parse(String json) {
        if (json == null || json.isBlank()) {
            log.warn("Quy tắc huy hiệu bị rỗng hoặc null");
            return Optional.empty();
        }

        JsonNode node;
        try {
            node = OBJECT_MAPPER.readTree(json);
            if (node != null && node.isTextual()) {
                String unwrapped = node.asText();
                if (unwrapped.isBlank()) {
                    log.warn("Quy tắc huy hiệu dạng chuỗi JSON bọc nhưng rỗng: {}", json);
                    return Optional.empty();
                }
                node = OBJECT_MAPPER.readTree(unwrapped);
            }
        } catch (JsonProcessingException ex) {
            log.warn("Không đọc được JSON quy tắc huy hiệu '{}': {}", json, ex.getOriginalMessage());
            return Optional.empty();
        }

        if (node == null || !node.isObject()) {
            log.warn("Quy tắc huy hiệu không phải đối tượng JSON hợp lệ: {}", json);
            return Optional.empty();
        }

        JsonNode typeNode = node.get("type");
        if (typeNode == null || !typeNode.isTextual() || typeNode.asText().isBlank()) {
            log.warn("Quy tắc huy hiệu thiếu trường type hợp lệ: {}", json);
            return Optional.empty();
        }

        String type = typeNode.asText();
        return switch (type) {
            case TYPE_SKILL_SCORE -> parseSkillScore(node, json);
            case TYPE_INTERNSHIP_FINAL_SCORE -> parseInternshipFinalScore(node, json);
            default -> {
                log.warn("Không hỗ trợ loại quy tắc huy hiệu '{}': {}", type, json);
                yield Optional.empty();
            }
        };
    }

    private Optional<BadgeRule> parseSkillScore(JsonNode node, String rawJson) {
        JsonNode skillCodeNode = node.get("skillCode");
        if (skillCodeNode == null || !skillCodeNode.isTextual()) {
            log.warn("Quy tắc SKILL_SCORE thiếu skillCode hợp lệ: {}", rawJson);
            return Optional.empty();
        }
        String skillCode = skillCodeNode.asText().trim().toUpperCase(Locale.ROOT);
        if (skillCode.isEmpty()) {
            log.warn("Quy tắc SKILL_SCORE có skillCode rỗng: {}", rawJson);
            return Optional.empty();
        }

        BigDecimal minScore = parseScoreInRange(node.get("minScore"), MAX_SKILL_SCORE);
        if (minScore == null) {
            log.warn("Quy tắc SKILL_SCORE có minScore không hợp lệ (yêu cầu 0..100): {}", rawJson);
            return Optional.empty();
        }

        int minSources = DEFAULT_MIN_SOURCES;
        JsonNode minSourcesNode = node.get("minSources");
        if (minSourcesNode != null && !minSourcesNode.isNull()) {
            if (!minSourcesNode.isIntegralNumber() || !minSourcesNode.canConvertToInt()) {
                log.warn("Quy tắc SKILL_SCORE có minSources không phải số nguyên hợp lệ: {}", rawJson);
                return Optional.empty();
            }
            minSources = minSourcesNode.intValue();
            if (minSources < 1) {
                log.warn("Quy tắc SKILL_SCORE có minSources nhỏ hơn 1: {}", rawJson);
                return Optional.empty();
            }
        }

        return Optional.of(new SkillScoreRule(skillCode, minScore, minSources));
    }

    private Optional<BadgeRule> parseInternshipFinalScore(JsonNode node, String rawJson) {
        BigDecimal minScore = parseScoreInRange(node.get("minScore"), MAX_INTERNSHIP_SCORE);
        if (minScore == null) {
            log.warn("Quy tắc INTERNSHIP_FINAL_SCORE có minScore không hợp lệ (yêu cầu 0..10): {}", rawJson);
            return Optional.empty();
        }
        return Optional.of(new InternshipFinalScoreRule(minScore));
    }

    private BigDecimal parseScoreInRange(JsonNode scoreNode, BigDecimal max) {
        if (scoreNode == null || !scoreNode.isNumber()) {
            return null;
        }
        BigDecimal value = scoreNode.decimalValue();
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(max) > 0) {
            return null;
        }
        return value;
    }
}
