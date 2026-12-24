package com.rikkei.jobs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.ai.entity.AiDraft.Warning;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CvFactCheckerTest {

    private static final List<String> CATALOG = List.of("Java", "JavaScript", "ReactJS", "Node.js", "SQL", "HTML/CSS",
            "C#/.NET", "Go", "CI/CD", "Kubernetes", "Spring Boot", "Giao tiếp");
    private static final String EVIDENCE = """
            Kỹ năng đã xác thực: JavaScript (82 điểm · Tốt); SQL (70 điểm · Khá)
            Dự án: Cổng tuyển dụng; vai trò: Backend Developer; thời gian: 06/2026 – 08/2026
            Công nghệ: ReactJS, HTML/CSS
            Giảm 30% thời gian tải, nhóm 5 người
            Học vấn: Đại học A; ngành: Phần mềm
            GPA: 3,2""";

    private static List<String> warn(String output) {
        return CvFactChecker.check(output, EVIDENCE, "Frontend Engineer", CATALOG).stream().map(Warning::value).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Lập trình viên có kinh nghiệm JavaScript, SQL và React.",
        "Vai trò Backend Developer, dùng ReactJS và html/css.",
        "Muốn làm Frontend Engineer trong ngành IT.",
        "Giảm 30% thời gian tải, nhóm 5 người, từ 6/2026 đến 08/2026, GPA 3.2.",
        "Cải thiện 30 % thời gian. Nhóm 5 người.",
    })
    void factsFromProfileAreNotFlagged(String output) {
        assertThat(warn(output)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Thành thạo Kubernetes. | Kubernetes",
        "Thành thạo kubernetes. | kubernetes",
        "Kubernetes là thế mạnh. | Kubernetes",
        // Có JavaScript không có nghĩa là có Java.
        "Lập trình Java tốt. | Java",
        "Biết Go và tiếng Việt. | Go",
        "Dùng NodeJS ở máy chủ. | NodeJS",
        "Viết ứng dụng .NET. | .NET",
        "Kỹ năng giao tiếp tốt. | giao tiếp",
        // Công nghệ ngoài danh mục.
        "Xử lý hàng đợi bằng Kafka. | Kafka",
        "Triển khai: GitLab. | GitLab",
        "Giảm 45% thời gian. | 45%",
        // 30% có trong hồ sơ, 30 người thì không.
        "Dẫn dắt 30 người. | 30",
        "Có 3 năm kinh nghiệm. | 3",
        "GPA 3.6. | 3.6",
    })
    void inventedFactsAreFlagged(String output, String expected) {
        assertThat(warn(output)).containsExactly(expected);
    }

    @Test
    void repeatedDetailIsFlaggedOnceAndSpringBootIsOneName() {
        assertThat(warn("Dùng Spring Boot. Giỏi Spring Boot và Kubernetes, kubernetes.")).containsExactly("Kubernetes", "Spring Boot");
    }

    @Test
    void mentionsMatchesWholeSkillNames() {
        assertThat(CvFactChecker.mentions(EVIDENCE, "Java")).isFalse();
        assertThat(CvFactChecker.mentions(EVIDENCE, "React.js")).isTrue();
        assertThat(CvFactChecker.mentions("Viết HTML5 và CSS", "HTML/CSS")).isTrue();
    }
}
