package com.rikkei.jobs.ai.config;

/** Dạng API của nhà cung cấp. Biến AI_PROVIDER nhận openai, gemini, claude, mock. CUSTOM: hãng khác, tương thích OpenAI. Model mặc định là model rẻ nhất còn được hỗ trợ của từng hãng (12/2026). */
public enum AiProvider {
    OPENAI("OpenAI", "gpt-6-luna", "https://api.openai.com/v1"),
    GEMINI("Gemini", "gemini-3.1-flash-lite", "https://generativelanguage.googleapis.com/v1beta"),
    CLAUDE("Claude", "claude-haiku-5-5", "https://api.anthropic.com/v1"),
    CUSTOM("", "", null),
    MOCK("Mock", "mock", null);

    private final String label;
    private final String defaultModel;
    private final String baseUrl;

    AiProvider(String label, String defaultModel, String baseUrl) {
        this.label = label;
        this.defaultModel = defaultModel;
        this.baseUrl = baseUrl;
    }

    public String label() {
        return label;
    }

    /** null với CUSTOM và MOCK. */
    public String baseUrl() {
        return baseUrl;
    }

    public String defaultModel() {
        return defaultModel;
    }
}
