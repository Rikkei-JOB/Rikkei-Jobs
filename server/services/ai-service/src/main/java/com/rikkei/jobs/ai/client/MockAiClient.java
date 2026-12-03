package com.rikkei.jobs.ai.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI_PROVIDER=mock: không gọi mạng, không cần khoá API. Ghép câu từ dữ liệu trong prompt gợi ý việc làm (AI-01)
 * để mỗi JD có nhận xét riêng khi demo; prompt không đúng mẫu đó thì trả {@link #RESPONSE}.
 */
public class MockAiClient implements AiClient {

    public static final String RESPONSE = "[Mock] Đây là câu trả lời mẫu, đặt AI_PROVIDER và AI_API_KEY để dùng AI thật.";

    private static final Pattern SCORE = Pattern.compile("Điểm khớp: (\\d+)/100");
    private static final Pattern MET = Pattern.compile("Kỹ năng đã đạt[^:]*: (.*)\\.$", Pattern.MULTILINE);
    private static final Pattern MISSING = Pattern.compile("Kỹ năng chưa đạt[^:]*: (.*)\\.$", Pattern.MULTILINE);
    /** Một mục "Tên kỹ năng 82/60 (bắt buộc)"; tên có thể có dấu cách. */
    private static final Pattern ITEM = Pattern.compile("^(.+?) \\d+/\\d+( \\(bắt buộc\\))?$");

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
