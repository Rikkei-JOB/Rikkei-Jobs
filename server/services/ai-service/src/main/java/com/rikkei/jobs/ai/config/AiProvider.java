package com.rikkei.jobs.ai.config;

/** Giá trị của biến AI_PROVIDER (không phân biệt hoa thường). Model mặc định là model rẻ nhất còn được hỗ trợ của từng hãng (12/2026). */
public enum AiProvider {
    OPENAI("gpt-6-luna"),
    GEMINI("gemini-2.5-flash-lite"),
    CLAUDE("claude-haiku-5-5"),
    MOCK("mock");

    private final String defaultModel;

    AiProvider(String defaultModel) {
        this.defaultModel = defaultModel;
    }

    public String defaultModel() {
        return defaultModel;
    }
}
