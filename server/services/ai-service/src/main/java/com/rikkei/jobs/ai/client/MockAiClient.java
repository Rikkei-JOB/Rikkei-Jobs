package com.rikkei.jobs.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI_PROVIDER=mock: không gọi mạng, không cần khoá API. Ghép câu từ dữ liệu trong prompt gợi ý việc làm (AI-01),
 * viết CV (AI-02), luyện phỏng vấn (AI-03) hoặc trợ lý (AI-04) để có nội dung riêng khi demo; prompt không đúng mẫu nào thì trả {@link #RESPONSE}.
 */
public class MockAiClient implements AiClient {

    public static final String RESPONSE = "[Mock] Đây là câu trả lời mẫu, quản trị vào Cấu hình AI nhập nhà cung cấp và API key để dùng AI thật.";

    /** Hai mốc của prompt viết CV, CvWriteText dùng chung để prompt và mock không lệch nhau. */
    public static final String CV_DATA = "DỮ LIỆU HỒ SƠ:\n";
    public static final String CV_SUMMARY = "phần giới thiệu bản thân trong CV";

    /** Các mốc của prompt luyện phỏng vấn, PracticeText dùng chung để prompt và mock không lệch nhau. */
    public static final String PRACTICE_QUESTIONS = "Sinh đúng 5 câu hỏi phỏng vấn";
    public static final String PRACTICE_SKILLS = "Kỹ năng JD yêu cầu: ";
    public static final String PRACTICE_GRADE = "Chấm câu trả lời phỏng vấn";
    public static final String PRACTICE_ANSWER = "CÂU TRẢ LỜI:";
    public static final String PRACTICE_SUMMARY = "Tóm tắt buổi luyện phỏng vấn";
    public static final String PRACTICE_SCORE = "Điểm: ";

    /** Các mốc của prompt trợ lý, ChatText dùng chung để prompt và mock không lệch nhau. */
    public static final String CHAT_VERIFIED = ": đã xác thực ";
    public static final String CHAT_REFUSAL = "Mình chỉ hỗ trợ các câu hỏi về nghề nghiệp, học tập và tuyển dụng. "
            + "Bạn muốn hỏi gì về định hướng công việc, kỹ năng hay chuẩn bị ứng tuyển không?";

    private static final Pattern CHAT_SKILL = Pattern.compile("^- (.+?)" + CHAT_VERIFIED + "(\\d+)/100", Pattern.MULTILINE);
    /** Mock không hiểu câu hỏi: coi là đúng chủ đề khi có một trong các từ này. */
    private static final Pattern CHAT_ON_TOPIC = Pattern.compile("nghề|việc làm|công việc|học|kỹ năng|\\bcv\\b|hồ sơ|phỏng vấn"
            + "|tuyển|ứng tuyển|lương|thực tập|lập trình|dự án|kinh nghiệm|chứng chỉ|lộ trình|\\bjava\\b|backend|frontend"
            + "|developer|tester|\\bjd\\b");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PRACTICE_SKILL_LINE = Pattern.compile("^" + PRACTICE_SKILLS + "(.*)$", Pattern.MULTILINE);
    private static final Pattern PRACTICE_SCORES = Pattern.compile("\\((TECH|BEHAVIOR)\\) " + PRACTICE_SCORE + "(\\d+)/10");

    private static final Pattern CV_POSITION = Pattern.compile("^Vị trí ứng tuyển: (.*)\\.$", Pattern.MULTILINE);
    private static final Pattern CV_EMPHASIS = Pattern.compile("^Nhấn vào kỹ năng [^:]*: (.*)\\.$", Pattern.MULTILINE);
    private static final Pattern CV_SKILLS = Pattern.compile("^Kỹ năng đã xác thực: (.*)$", Pattern.MULTILINE);
    private static final Pattern CV_PROJECT =
            Pattern.compile("^(?:Dự án|Thực tập): ([^;\\n]+)(?:; vai trò: ([^;\\n]+))?", Pattern.MULTILINE);
    private static final Pattern CV_TECH = Pattern.compile("^Công nghệ: (.*)$", Pattern.MULTILINE);

    private static final Pattern SCORE = Pattern.compile("Điểm khớp: (\\d+)/100");
    private static final Pattern MET = Pattern.compile("Kỹ năng đã đạt[^:]*: (.*)\\.$", Pattern.MULTILINE);
    private static final Pattern MISSING = Pattern.compile("Kỹ năng chưa đạt[^:]*: (.*)\\.$", Pattern.MULTILINE);
    /** Một mục "Tên kỹ năng 82/60 (bắt buộc)"; tên có thể có dấu cách. */
    private static final Pattern ITEM = Pattern.compile("^(.+?) \\d+/\\d+( \\(bắt buộc\\))?$");

    private final String cvExtra;
    private final long chatDelayMs;

    public MockAiClient() {
        this(null, 0);
    }

    /** cvExtra: câu chèn thêm vào bản viết CV (AI_MOCK_CV_EXTRA). chatDelayMs: nghỉ giữa hai từ của trợ lý, để thấy chữ hiện dần. */
    public MockAiClient(String cvExtra, long chatDelayMs) {
        this.cvExtra = cvExtra;
        this.chatDelayMs = chatDelayMs;
    }

    /** Mock không có tokenizer: ước lượng 1 token ≈ 4 ký tự để biểu đồ token vẫn có số khi demo. */
    @Override
    public AiReply complete(String prompt, AiOptions options) {
        String text = complete(prompt);
        return new AiReply(text, estimateTokens(prompt), estimateTokens(text));
    }

    /** Chỉ xét câu hỏi mới nhất: tin cũ và quy tắc hệ thống luôn có chữ "nghề nghiệp". */
    @Override
    public AiReply stream(ChatPrompt prompt, AiOptions options, Consumer<String> onDelta) {
        String text = CHAT_ON_TOPIC.matcher(prompt.lastQuestion().toLowerCase(Locale.ROOT)).find()
                ? careerAdvice(prompt.system()) : "[Mock] " + CHAT_REFUSAL;
        for (String word : text.split("(?<=\\s)")) {
            try {
                Thread.sleep(chatDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Đã dừng", e);
            }
            onDelta.accept(word);
        }
        return new AiReply(text, estimateTokens(prompt.asText()), estimateTokens(text));
    }

    private static String careerAdvice(String system) {
        List<String> skills = new ArrayList<>();
        Matcher m = CHAT_SKILL.matcher(system);
        while (m.find() && skills.size() < 3) {
            skills.add(m.group(1) + " (" + m.group(2) + "/100)");
        }
        return "[Mock] Gợi ý dựa trên hồ sơ năng lực của bạn:\n\n"
                + (skills.isEmpty() ? "- **Điểm đang có:** chưa có kỹ năng nào được xác thực.\n"
                        : "- **Điểm đang có:** " + String.join(", ", skills) + ".\n")
                + "- **Nên học tiếp:** chọn một kỹ năng mà tin tuyển dụng bạn nhắm tới yêu cầu, rồi làm một dự án nhỏ với nó.\n"
                + "- **Chuẩn bị ứng tuyển:** cập nhật CV và luyện phỏng vấn theo JD.\n\n"
                + "Bạn đang nhắm tới vị trí nào?";
    }

    static int estimateTokens(String text) {
        return Math.max(1, (text.length() + 3) / 4);
    }

    public String complete(String prompt) {
        if (prompt.contains(PRACTICE_QUESTIONS)) {
            return practiceQuestions(prompt);
        }
        if (prompt.contains(PRACTICE_GRADE)) {
            return practiceGrade(prompt);
        }
        if (prompt.contains(PRACTICE_SUMMARY)) {
            return practiceSummary(prompt);
        }
        if (prompt.contains(CV_DATA)) {
            return writeCv(prompt);
        }
        Matcher score = SCORE.matcher(prompt);
        Matcher met = MET.matcher(prompt);
        Matcher missing = MISSING.matcher(prompt);
        if (!score.find() || !met.find() || !missing.find()) {
            return RESPONSE;
        }
        int percent = Integer.parseInt(score.group(1));
        List<String> metNames = names(met.group(1));
        List<String> missingNames = names(missing.group(1));

        String verdict = percent >= 70 ? "Vị trí này khá phù hợp với bạn"
                : percent >= 40 ? "Vị trí này phù hợp một phần với bạn"
                : "Vị trí này hiện chưa phù hợp lắm với bạn";
        StringBuilder sb = new StringBuilder("[Mock] ").append(verdict).append(" (khớp ").append(percent).append("%).");
        if (!metNames.isEmpty()) {
            sb.append(" Điểm mạnh: ").append(String.join(", ", metNames)).append('.');
        }
        if (missingNames.isEmpty()) {
            sb.append(" Bạn đã đạt đủ mức JD yêu cầu.");
        } else {
            sb.append(" Cần bổ sung: ").append(String.join(", ", missingNames)).append('.');
        }
        return sb.toString();
    }

    private String writeCv(String prompt) {
        String data = prompt.substring(prompt.indexOf(CV_DATA) + CV_DATA.length());
        List<String> sentences = new ArrayList<>();
        Matcher emphasis = CV_EMPHASIS.matcher(prompt);
        Matcher project = CV_PROJECT.matcher(data);
        boolean hasProject = project.find();
        String joined = hasProject ? "Tham gia " + project.group(1).strip()
                + (project.group(2) == null ? "" : " với vai trò " + project.group(2).strip()) + "." : null;

        boolean summary = prompt.contains(CV_SUMMARY);
        if (summary) {
            Matcher position = CV_POSITION.matcher(prompt);
            Matcher skills = CV_SKILLS.matcher(data);
            String who = "Ứng viên" + (position.find() ? " vị trí " + position.group(1) : "");
            // "Java (82 điểm · Tốt)" -> "Java"
            sentences.add(skills.find()
                    ? who + " có kỹ năng đã được xác thực: " + skills.group(1).replaceAll(" \\([^)]*\\)", "").replace(";", ",") + "."
                    : who + " ham học hỏi.");
        }
        if (joined != null) {
            sentences.add(joined);
        }
        Matcher tech = CV_TECH.matcher(data);
        if (!summary && tech.find()) {
            sentences.add("Sử dụng " + tech.group(1) + ".");
        }
        if (emphasis.find()) {
            sentences.add("Thế mạnh: " + emphasis.group(1) + ".");
        }
        if (cvExtra != null && !cvExtra.isBlank()) {
            sentences.add(cvExtra.strip());
        }
        return String.join(summary ? " " : "\n", sentences);
    }

    /** 3 câu kỹ thuật lấy lần lượt kỹ năng JD (thiếu thì dùng câu chung), 2 câu hành vi cố định. */
    private static String practiceQuestions(String prompt) {
        Matcher line = PRACTICE_SKILL_LINE.matcher(prompt);
        List<String> skills = line.find() ? Arrays.stream(line.group(1).split(",")).map(String::strip)
                .filter(x -> !x.isEmpty()).toList() : List.of();
        List<Map<String, String>> questions = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            questions.add(question("TECH", i < skills.size()
                    ? "[Mock] Kể một lần bạn dùng " + skills.get(i) + " để giải quyết một vấn đề cụ thể: vấn đề là gì, bạn làm thế nào?"
                    : "[Mock] Mô tả phần việc kỹ thuật khó nhất bạn từng làm và cách bạn xử lý."));
        }
        questions.add(question("BEHAVIOR", "[Mock] Kể về một lần bạn bất đồng ý kiến với đồng đội. Bạn đã xử lý ra sao?"));
        questions.add(question("BEHAVIOR", "[Mock] Khi gần hạn nộp mà phát hiện lỗi lớn, bạn sẽ làm gì?"));
        return toJson(Map.of("questions", questions));
    }

    /** Điểm theo độ dài câu trả lời để demo thấy điểm thay đổi: 3 điểm + 1 điểm mỗi 8 từ, tối đa 10. */
    private static String practiceGrade(String prompt) {
        int from = prompt.indexOf("<<<", prompt.indexOf(PRACTICE_ANSWER)) + 3;
        String answer = prompt.substring(from, Math.max(from, prompt.indexOf(">>>", from))).strip();
        int words = answer.isEmpty() ? 0 : answer.split("\\s+").length;
        int score = Math.min(10, 3 + words / 8);
        Map<String, Object> grade = new LinkedHashMap<>();
        grade.put("score", score);
        grade.put("feedback", score >= 8 ? "[Mock] Câu trả lời đầy đủ, có ví dụ và trình bày rõ ràng."
                : score >= 5 ? "[Mock] Trả lời đúng hướng nhưng còn thiếu ví dụ cụ thể và kết quả đạt được."
                : "[Mock] Câu trả lời quá ngắn, chưa nêu được bối cảnh, cách làm và kết quả.");
        grade.put("suggestion", "[Mock] Trả lời theo khung STAR: Bối cảnh, Nhiệm vụ, Hành động bạn đã làm, Kết quả đo được.");
        return toJson(grade);
    }

    private static String practiceSummary(String prompt) {
        Matcher m = PRACTICE_SCORES.matcher(prompt);
        int tech = 0, techCount = 0, behavior = 0, behaviorCount = 0;
        while (m.find()) {
            int score = Integer.parseInt(m.group(2));
            if (m.group(1).equals("TECH")) {
                tech += score;
                techCount++;
            } else {
                behavior += score;
                behaviorCount++;
            }
        }
        boolean techBetter = techCount > 0 && behaviorCount > 0 && tech * behaviorCount >= behavior * techCount;
        return "Điểm mạnh: [Mock] " + (techBetter ? "Phần kỹ thuật trả lời tốt hơn, nắm được kỹ năng JD yêu cầu."
                : "Phần hành vi trả lời tốt hơn, biết kể tình huống làm việc nhóm.")
                + "\nĐiểm yếu: [Mock] " + (techBetter ? "Câu hành vi còn chung chung, nên kể theo khung STAR."
                : "Câu kỹ thuật thiếu ví dụ thực tế, nên nêu rõ đã làm gì và kết quả.");
    }

    private static Map<String, String> question(String type, String question) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("type", type);
        q.put("question", question);
        return q;
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> names(String list) {
        List<String> out = new ArrayList<>();
        if (list.equals("không có")) {
            return out;
        }
        for (String part : list.split("; ")) {
            Matcher m = ITEM.matcher(part.trim());
            out.add(m.matches() ? m.group(1) : part.trim());
        }
        return out;
    }
}
