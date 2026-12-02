package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.learning.dto.request.SetTargetRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SetTargetRequestTest {

    private static final String EXPECTED_MESSAGE = "Chỉ chọn đúng một trong positionId hoặc jobId";

    private static ValidatorFactory validatorFactory;
    private static Validator validator;
    private final ObjectMapper objectMapper = new ObjectMapper();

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
    void bothNullIsInvalid() {
        SetTargetRequest request = new SetTargetRequest(null, null);

        Set<ConstraintViolation<SetTargetRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<SetTargetRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("exactlyOneTarget");
        assertThat(violation.getMessage()).isEqualTo(EXPECTED_MESSAGE);
    }

    @Test
    void bothSetIsInvalid() {
        SetTargetRequest request = new SetTargetRequest(UUID.randomUUID(), UUID.randomUUID());

        Set<ConstraintViolation<SetTargetRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        ConstraintViolation<SetTargetRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("exactlyOneTarget");
        assertThat(violation.getMessage()).isEqualTo(EXPECTED_MESSAGE);
    }

    @Test
    void onlyPositionIsValid() {
        SetTargetRequest request = new SetTargetRequest(UUID.randomUUID(), null);

        Set<ConstraintViolation<SetTargetRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }

    @Test
    void onlyJobIsValid() {
        SetTargetRequest request = new SetTargetRequest(null, UUID.randomUUID());

        Set<ConstraintViolation<SetTargetRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }

    @Test
    void jacksonReadsBothFieldsAndIgnoresDerivedProperty() throws Exception {
        UUID positionId = UUID.fromString("00000000-0000-0000-0004-000000000001");
        UUID jobId = UUID.fromString("00000000-0000-0000-0005-000000000007");

        SetTargetRequest fromPosition =
                objectMapper.readValue("{\"positionId\":\"" + positionId + "\"}", SetTargetRequest.class);
        assertThat(fromPosition.positionId()).isEqualTo(positionId);
        assertThat(fromPosition.jobId()).isNull();

        SetTargetRequest fromJob =
                objectMapper.readValue("{\"jobId\":\"" + jobId + "\"}", SetTargetRequest.class);
        assertThat(fromJob.positionId()).isNull();
        assertThat(fromJob.jobId()).isEqualTo(jobId);

        String json = objectMapper.writeValueAsString(fromPosition);
        assertThat(json).doesNotContain("exactlyOneTarget");
    }
}
