package com.rikkei.jobs.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Biến môi trường app.ai.*. Provider và model ở đây chỉ dùng để tạo dòng ai_config lần đầu (AI-05); sau đó quản trị
 * đổi trên màn "Cấu hình AI". API key luôn đọc từ biến môi trường, không lưu DB.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.ai")
public class AiProperties {

    private AiProvider provider = AiProvider.MOCK;
    /** Khoá của {@link #provider} (AI_API_KEY). */
    private String apiKey;
    /** Khoá riêng từng provider, để quản trị đổi provider không cần đổi biến môi trường. */
    private String openaiApiKey;
    private String geminiApiKey;
    private String claudeApiKey;
    /** Trống thì dùng {@link AiProvider#defaultModel()}. */
    private String model;
    private int timeoutSeconds = 10;
    /** Trợ lý trả lời dần nên được chờ lâu hơn: tổng thời gian tối đa của một câu trả lời. */
    private int chatTimeoutSeconds = 60;
    private int recommendationTtlHours = 24;
    /** Câu mock chèn thêm vào cuối bản viết CV (AI-02), để thử cảnh báo "không có trong hồ sơ". */
    private String mockCvExtra;
    /** Mock nghỉ bấy nhiêu ms giữa hai từ của trợ lý, để thấy chữ hiện dần và thử nút dừng. */
    private long mockChatDelayMs = 30;

    public String effectiveModel() {
        return model == null || model.isBlank() ? provider.defaultModel() : model;
    }

    /** Khoá riêng của provider; không có thì dùng AI_API_KEY nếu provider trùng AI_PROVIDER. */
    public String apiKeyFor(AiProvider p) {
        String own = switch (p) {
            case OPENAI -> openaiApiKey;
            case GEMINI -> geminiApiKey;
            case CLAUDE -> claudeApiKey;
            case MOCK -> null;
        };
        if (own != null && !own.isBlank()) {
            return own;
        }
        return p == provider && apiKey != null && !apiKey.isBlank() ? apiKey : null;
    }
}
