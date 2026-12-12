package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.PracticeQuestion;
import java.util.UUID;

/** answer..suggestion là null khi chưa trả lời câu này. */
public record PracticeQuestionResponse(UUID id, int order, PracticeQuestion.Type type, String question, String answer,
                                       Integer score, String feedback, String suggestion) {

    public static PracticeQuestionResponse of(PracticeQuestion q) {
        return new PracticeQuestionResponse(q.getId(), q.getOrder(), q.getType(), q.getQuestion(), q.getAnswer(),
                q.getScore(), q.getFeedback(), q.getSuggestion());
    }
}
