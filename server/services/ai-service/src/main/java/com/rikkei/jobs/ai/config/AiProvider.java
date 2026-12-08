package com.rikkei.jobs.ai.config;

/** Giá trị của biến AI_PROVIDER (không phân biệt hoa thường). */
public enum AiProvider {
    OPENAI("gpt-4o-mini"),
    GEMINI("gemini-flash-latest"),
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
