package com.rikkei.jobs.ai.client;

import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Prompt của trợ lý (AI-04): quy tắc hệ thống tách khỏi lời người dùng, để người dùng không viết đè được quy tắc.
 * turns xen kẽ người dùng / trợ lý, tin cuối là câu hỏi mới.
 */
public record ChatPrompt(String system, List<Turn> turns) {

    public record Turn(boolean fromUser, String content) {
    }

    public ChatPrompt map(UnaryOperator<String> change) {
        return new ChatPrompt(change.apply(system),
                turns.stream().map(t -> new Turn(t.fromUser(), change.apply(t.content()))).toList());
    }

    public String lastQuestion() {
        return turns.getLast().content();
    }

    /** Bản gộp để ghi ai_logs. */
    public String asText() {
        return "SYSTEM: " + system + turns.stream().map(t -> (t.fromUser() ? "\nUSER: " : "\nASSISTANT: ") + t.content())
                .collect(Collectors.joining());
    }
}
