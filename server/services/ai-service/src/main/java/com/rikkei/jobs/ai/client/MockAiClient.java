package com.rikkei.jobs.ai.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI_PROVIDER=mock: không gọi mạng, không cần khoá API. Ghép câu từ dữ liệu trong prompt gợi ý việc làm (AI-01)
 * hoặc viết CV (AI-02) để có nội dung riêng khi demo; prompt không đúng mẫu nào thì trả {@link #RESPONSE}.
 */
public class MockAiClient implements AiClient {

    public static final String RESPONSE = "[Mock] Đây là câu trả lời mẫu, đặt AI_PROVIDER và AI_API_KEY để dùng AI thật.";

    /** Hai mốc của prompt viết CV, CvWriteText dùng chung để prompt và mock không lệch nhau. */
    public static final String CV_DATA = "DỮ LIỆU HỒ SƠ:\n";
    public static final String CV_SUMMARY = "phần giới thiệu bản thân trong CV";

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

    public MockAiClient() {
        this(null);
    }

    /** cvExtra: câu chèn thêm vào bản viết CV (AI_MOCK_CV_EXTRA). */
    public MockAiClient(String cvExtra) {
        this.cvExtra = cvExtra;
    }

    /** Mock không có tokenizer: ước lượng 1 token ≈ 4 ký tự để biểu đồ token vẫn có số khi demo. */
    @Override
    public AiReply complete(String prompt, AiOptions options) {
        String text = complete(prompt);
        return new AiReply(text, estimateTokens(prompt), estimateTokens(text));
    }

    static int estimateTokens(String text) {
        return Math.max(1, (text.length() + 3) / 4);
    }

    public String complete(String prompt) {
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
