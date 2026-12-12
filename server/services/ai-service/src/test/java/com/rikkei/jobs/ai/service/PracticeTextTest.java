package com.rikkei.jobs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.ai.entity.PracticeQuestion.Type;
import org.junit.jupiter.api.Test;

class PracticeTextTest {

    private static final String FIVE = """
            {"questions":[{"type":"BEHAVIOR","question":"b1"},{"type":"tech","question":"t1"},
            {"type":"TECH","question":"t2"},{"type":"BEHAVIOR","question":"b2"},{"type":"TECH","question":"t3"}]}""";

    @Test
    void questionsAcceptMarkdownWrapAndPutTechFirst() {
        assertThat(PracticeText.parseQuestions("```json\n" + FIVE + "\n```")).hasValueSatisfying(qs -> {
            assertThat(qs).extracting(PracticeText.Generated::type)
                    .containsExactly(Type.TECH, Type.TECH, Type.TECH, Type.BEHAVIOR, Type.BEHAVIOR);
            assertThat(qs.get(0).question()).isEqualTo("t1");
        });
    }

    @Test
    void questionsRejectWrongShape() {
        assertThat(PracticeText.parseQuestions("không phải JSON")).isEmpty();
        assertThat(PracticeText.parseQuestions("{\"questions\":{}}")).isEmpty();
        assertThat(PracticeText.parseQuestions(FIVE.replace("\"tech\"", "\"BEHAVIOR\""))).isEmpty();
        assertThat(PracticeText.parseQuestions(FIVE.replace("\"t2\"", "\"  \""))).isEmpty();
        assertThat(PracticeText.parseQuestions(FIVE.replace("\"tech\"", "\"OTHER\""))).isEmpty();
    }

    @Test
    void gradeNeedsIntegerScoreInRangeAndText() {
        assertThat(PracticeText.parseGrade("{\"score\":7,\"feedback\":\"ok\",\"suggestion\":\"tốt hơn\"}"))
                .hasValueSatisfying(g -> assertThat(g.score()).isEqualTo(7));
        assertThat(PracticeText.parseGrade("{\"score\":11,\"feedback\":\"ok\",\"suggestion\":\"x\"}")).isEmpty();
        assertThat(PracticeText.parseGrade("{\"score\":7.5,\"feedback\":\"ok\",\"suggestion\":\"x\"}")).isEmpty();
        assertThat(PracticeText.parseGrade("{\"score\":\"7\",\"feedback\":\"ok\",\"suggestion\":\"x\"}")).isEmpty();
        assertThat(PracticeText.parseGrade("{\"score\":7,\"feedback\":\"\",\"suggestion\":\"x\"}")).isEmpty();
    }
}
