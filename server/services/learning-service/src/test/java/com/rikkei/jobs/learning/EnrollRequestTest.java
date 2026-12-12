package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.request.EnrollRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class EnrollRequestTest {

    private static final String MSG_COURSE_BLANK = "Mã khoá học không được để trống";
    private static final String MSG_COURSE_SIZE = "Mã khoá học tối đa 100 ký tự";
    private static final String MSG_SKILL_NULL = "Kỹ năng không được để trống";

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDownValidator() {
        validatorFactory.close();
    }

    @Test
    void validRequestHasNoViolations() {
        EnrollRequest request = new EnrollRequest("LMS-C-JAVA-01", UUID.randomUUID());

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }

    @Test
    void lmsCourseIdAtMaxLengthIsValid() {
        EnrollRequest request = new EnrollRequest("a".repeat(100), UUID.randomUUID());

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }

    @Test
    void nullLmsCourseIdIsInvalid() {
        EnrollRequest request = new EnrollRequest(null, UUID.randomUUID());

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<EnrollRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("lmsCourseId");
        assertThat(violation.getMessage()).isEqualTo(MSG_COURSE_BLANK);
    }

    @Test
    void emptyLmsCourseIdIsInvalid() {
        EnrollRequest request = new EnrollRequest("", UUID.randomUUID());

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<EnrollRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("lmsCourseId");
        assertThat(violation.getMessage()).isEqualTo(MSG_COURSE_BLANK);
    }

    @Test
    void blankLmsCourseIdIsInvalid() {
        EnrollRequest request = new EnrollRequest("   ", UUID.randomUUID());

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<EnrollRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("lmsCourseId");
        assertThat(violation.getMessage()).isEqualTo(MSG_COURSE_BLANK);
    }

    @Test
    void lmsCourseIdOverMaxLengthIsInvalid() {
        EnrollRequest request = new EnrollRequest("a".repeat(101), UUID.randomUUID());

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<EnrollRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("lmsCourseId");
        assertThat(violation.getMessage()).isEqualTo(MSG_COURSE_SIZE);
    }

    @Test
    void nullSkillIdIsInvalid() {
        EnrollRequest request = new EnrollRequest("LMS-C-JAVA-01", null);

        Set<ConstraintViolation<EnrollRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<EnrollRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("skillId");
        assertThat(violation.getMessage()).isEqualTo(MSG_SKILL_NULL);
    }
}
