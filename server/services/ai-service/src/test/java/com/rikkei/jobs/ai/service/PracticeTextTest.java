package com.rikkei.jobs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.ai.client.CompanyMatchClient.JobInfo;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import com.rikkei.jobs.ai.entity.PracticeQuestion.Type;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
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

    @Test
    void questionsPromptStripsHtmlAndKeepsLineBreaksBeforeMaxJdCut() {
        String prompt = PracticeText.questionsPrompt(
                job("<p>Java</p><ul><li>Spring</li></ul>", "<p><strong>PostgreSQL</strong></p><ul><li>Docker</li></ul>"),
                skills());

        assertThat(prompt)
                .contains("Java", "Spring")
                .contains("Mô tả JD:\nJava\nSpring\nPostgreSQL\nDocker\n")
                .doesNotContain("<p>", "</p>", "<ul>", "<li>", "</li>", "<strong>");

        // Thẻ HTML làm chuỗi thô > 2000 ký tự nhưng văn bản thuần <= 2000 thì phần đuôi vẫn giữ nguyên.
        String htmlExceedingRawLimit = "<p>" + "a".repeat(1990) + "</p><p>CUỐI</p>";
        assertThat(PracticeText.questionsPrompt(job(htmlExceedingRawLimit, null), skills()))
                .contains("a".repeat(1990) + "\nCUỐI\n")
                .doesNotContain("<p>");
    }

    @Test
    void questionsPromptPreservesPlainText() {
        String prompt = PracticeText.questionsPrompt(
                job("  Xây dựng API tuyển dụng.\nLàm việc nhóm.  ", "  Kinh nghiệm < 2 năm với Spring Boot.  "),
                skills());

        assertThat(prompt).contains("Mô tả JD:\nXây dựng API tuyển dụng.\nLàm việc nhóm.\nKinh nghiệm < 2 năm với Spring Boot.\n");
    }

    @Test
    void questionsPromptOmitsJdSectionWhenNullOrBlank() {
        assertThat(PracticeText.questionsPrompt(job(null, null), skills())).doesNotContain("Mô tả JD");
        assertThat(PracticeText.questionsPrompt(job("   ", ""), skills())).doesNotContain("Mô tả JD");
        assertThat(PracticeText.questionsPrompt(job("<p>  </p>", "<ul><li>&nbsp;</li></ul>"), skills()))
                .doesNotContain("Mô tả JD");
    }

    private static JobInfo job(String description, String requirements) {
        return new JobInfo(UUID.randomUUID(), "Backend Java Developer", "Backend", "JUNIOR", description, requirements);
    }

    private static List<SkillMatch> skills() {
        return List.of(new SkillMatch("Java", true, 60, new BigDecimal("80")));
    }
}
