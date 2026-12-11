package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.rikkei.jobs.assessment.dto.request.SelfAssessmentScoreRequest;
import com.rikkei.jobs.assessment.dto.request.SubmitSelfAssessmentRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Kiểm thử ràng buộc validation cho DTO gửi tự đánh giá. */
class SubmitSelfAssessmentRequestValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "70", "100"})
    void validScores_withNullNoteAndMaxLengthNote_passValidation(String scoreText) {
        SelfAssessmentScoreRequest withNullNote = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal(scoreText), null);
        SelfAssessmentScoreRequest withMaxNote = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal(scoreText), "a".repeat(1000));
        SubmitSelfAssessmentRequest request = new SubmitSelfAssessmentRequest(
                UUID.randomUUID(), List.of(withNullNote, withMaxNote));

        Set<ConstraintViolation<SubmitSelfAssessmentRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }

    @Test
    void scoreRequest_nullSkillId_failsValidation() {
        SelfAssessmentScoreRequest item = new SelfAssessmentScoreRequest(null, new BigDecimal("70"), null);

        Set<ConstraintViolation<SelfAssessmentScoreRequest>> violations = validator.validate(item);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("skillId", "Chọn kỹ năng"));
    }

    @Test
    void scoreRequest_nullScore_failsValidation() {
        SelfAssessmentScoreRequest item = new SelfAssessmentScoreRequest(UUID.randomUUID(), null, null);

        Set<ConstraintViolation<SelfAssessmentScoreRequest>> violations = validator.validate(item);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("score", "Nhập điểm"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "101"})
    void scoreRequest_outOfRange_failsValidation(String scoreText) {
        SelfAssessmentScoreRequest item = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal(scoreText), null);

        Set<ConstraintViolation<SelfAssessmentScoreRequest>> violations = validator.validate(item);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("score", "Điểm từ 0 đến 100"));
    }

    @Test
    void scoreRequest_fractionalScore_failsValidation() {
        SelfAssessmentScoreRequest item = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal("70.5"), null);

        Set<ConstraintViolation<SelfAssessmentScoreRequest>> violations = validator.validate(item);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("score", "Điểm phải là số nguyên"));
    }

    @Test
    void scoreRequest_aboveMaxAndFractional_failsValidation() {
        SelfAssessmentScoreRequest item = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal("100.5"), null);

        Set<ConstraintViolation<SelfAssessmentScoreRequest>> violations = validator.validate(item);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactlyInAnyOrder(
                        tuple("score", "Điểm từ 0 đến 100"),
                        tuple("score", "Điểm phải là số nguyên"));
    }

    @Test
    void scoreRequest_noteExceeds1000Chars_failsValidation() {
        SelfAssessmentScoreRequest item = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal("80"), "a".repeat(1001));

        Set<ConstraintViolation<SelfAssessmentScoreRequest>> violations = validator.validate(item);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("note", "Ghi chú tối đa 1000 ký tự"));
    }

    @Test
    void submitRequest_nullTemplateId_failsValidation() {
        SelfAssessmentScoreRequest validItem = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal("70"), null);
        SubmitSelfAssessmentRequest request = new SubmitSelfAssessmentRequest(null, List.of(validItem));

        Set<ConstraintViolation<SubmitSelfAssessmentRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("templateId", "Chọn mẫu đánh giá"));
    }

    @Test
    void submitRequest_emptyScores_failsValidation() {
        SubmitSelfAssessmentRequest request = new SubmitSelfAssessmentRequest(UUID.randomUUID(), List.of());

        Set<ConstraintViolation<SubmitSelfAssessmentRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactly(tuple("scores", "Cần ít nhất 1 kỹ năng"));
    }

    @Test
    void submitRequest_invalidNestedScoreItem_failsValidation() {
        SelfAssessmentScoreRequest validItem = new SelfAssessmentScoreRequest(
                UUID.randomUUID(), new BigDecimal("70"), "Ổn");
        SelfAssessmentScoreRequest invalidItem = new SelfAssessmentScoreRequest(
                null, new BigDecimal("70.5"), "x".repeat(1001));
        SubmitSelfAssessmentRequest request = new SubmitSelfAssessmentRequest(
                UUID.randomUUID(), List.of(validItem, invalidItem));

        Set<ConstraintViolation<SubmitSelfAssessmentRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage)
                .containsExactlyInAnyOrder(
                        tuple("scores[1].skillId", "Chọn kỹ năng"),
                        tuple("scores[1].score", "Điểm phải là số nguyên"),
                        tuple("scores[1].note", "Ghi chú tối đa 1000 ký tự"));
    }
}
