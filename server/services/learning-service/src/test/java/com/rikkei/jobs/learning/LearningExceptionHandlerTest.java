package com.rikkei.jobs.learning;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.exception.LearningExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class LearningExceptionHandlerTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new LearningExceptionHandler())
                .build();
    }

    @Test
    void returns503WithCustomMessageWhenLearningExceptionThrown() throws Exception {
        mvc.perform(get("/boom"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Không lấy được dữ liệu, vui lòng thử lại."));
    }

    @Test
    void returns503WithDefaultMessageWhenSingleArgConstructorUsed() throws Exception {
        mvc.perform(get("/boom-default"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value(LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage()));
    }

    @Test
    void returns409WhenAlreadyEnrolledThrown() throws Exception {
        mvc.perform(get("/already-enrolled"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_ENROLLED"))
                .andExpect(jsonPath("$.message").value("Bạn đã ghi danh khoá học này"));
    }

    @Test
    void returns409WhenLearningPathActiveThrown() throws Exception {
        mvc.perform(get("/path-active"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_ACTIVE"));
    }

    @Test
    void returns409WhenNoLearningStepsThrown() throws Exception {
        mvc.perform(get("/no-steps"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_LEARNING_STEPS"));
    }

    @Test
    void returns404WhenLearningPathNotFoundThrown() throws Exception {
        mvc.perform(get("/path-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_NOT_FOUND"));
    }

    @RestController
    static class ThrowingController {

        @GetMapping("/boom")
        String boom() {
            throw new LearningException(
                    LearningErrorCode.EXTERNAL_UNAVAILABLE, "Không lấy được dữ liệu, vui lòng thử lại.");
        }

        @GetMapping("/boom-default")
        String boomDefault() {
            throw new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE);
        }

        @GetMapping("/already-enrolled")
        String alreadyEnrolled() {
            throw new LearningException(LearningErrorCode.ALREADY_ENROLLED);
        }

        @GetMapping("/path-active")
        String pathActive() {
            throw new LearningException(LearningErrorCode.LEARNING_PATH_ACTIVE);
        }

        @GetMapping("/no-steps")
        String noSteps() {
            throw new LearningException(LearningErrorCode.NO_LEARNING_STEPS);
        }

        @GetMapping("/path-not-found")
        String pathNotFound() {
            throw new LearningException(LearningErrorCode.LEARNING_PATH_NOT_FOUND);
        }
    }
}
