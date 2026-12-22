package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.ProfileCvClient;
import com.rikkei.jobs.ai.client.ProfileCvClient.SkillScore;
import com.rikkei.jobs.ai.dto.response.ChatMessageResponse;
import com.rikkei.jobs.ai.dto.response.ConversationResponse;
import com.rikkei.jobs.ai.dto.response.PracticeQuestionResponse;
import com.rikkei.jobs.ai.dto.response.PracticeResponse;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.ChatConversation;
import com.rikkei.jobs.ai.entity.ChatConversation.Mode;
import com.rikkei.jobs.ai.entity.ChatMessage;
import com.rikkei.jobs.ai.entity.ChatMessage.Role;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.exception.ExternalUnavailableException;
import com.rikkei.jobs.ai.repository.ChatConversationRepository;
import com.rikkei.jobs.ai.repository.ChatMessageRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI-04: trợ lý. CAREER hỏi đáp tự do, tin lưu ở chat_messages. INTERVIEW chạy trên phiên AI-03
 * ({@link InterviewPracticeService}), tin nhắn dựng lại từ phiên đó. Lời gọi HTTP và AI chạy ngoài transaction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final InterviewPracticeService practices;
    private final ProfileCvClient profile;
    private final AiService aiService;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** INTERVIEW với JD đang luyện dở thì trả lại hội thoại của phiên đó. */
    public ConversationResponse create(UUID userId, Mode mode, UUID jobId, String authorization) {
        if ((mode == Mode.INTERVIEW) != (jobId != null)) {
            throw new BadRequestException(mode == Mode.INTERVIEW ? "Chọn tin tuyển dụng để luyện phỏng vấn."
                    : "jobId chỉ dùng cho chế độ INTERVIEW.");
        }
        ChatConversation c = new ChatConversation();
        c.setUserId(userId);
        c.setMode(mode);
        c.setTitle(ChatText.NEW_TITLE);
        c.setCreatedAt(Instant.now(clock));
        if (mode == Mode.CAREER) {
            return ConversationResponse.of(conversations.save(c));
        }
        PracticeResponse p = practices.start(userId, jobId, authorization);
        c.setJobId(jobId);
        c.setPracticeId(p.id());
        c.setTitle(p.jobTitle());
        return ConversationResponse.of(conversations.findByPracticeId(p.id()).orElseGet(() -> {
            try {
                return conversations.saveAndFlush(c);
            } catch (DataIntegrityViolationException e) {
                // Hai lần bấm cùng lúc: lấy hội thoại của lần kia.
                return conversations.findByPracticeId(p.id()).orElseThrow(() -> e);
            }
        }));
    }

    /** Luyện lại buổi đang dở: giữ hội thoại, thay bằng 5 câu mới, đưa lên đầu danh sách. */
    public ConversationResponse restart(UUID userId, UUID conversationId, String authorization) {
        ChatConversation c = owned(userId, conversationId);
        if (c.getMode() != Mode.INTERVIEW) {
            throw new BadRequestException("Chỉ luyện lại được buổi luyện phỏng vấn.");
        }
        practices.restart(userId, c.getPracticeId(), authorization);
        c.setCreatedAt(Instant.now(clock));
        return ConversationResponse.of(conversations.save(c));
    }

    public List<ConversationResponse> list(UUID userId) {
        return conversations.findByUserIdOrderByCreatedAtDesc(userId).stream().map(ConversationResponse::of).toList();
    }

    public List<ChatMessageResponse> messages(UUID userId, UUID conversationId) {
        ChatConversation c = owned(userId, conversationId);
        return c.getMode() == Mode.INTERVIEW
                ? ChatText.interview(practices.get(userId, c.getPracticeId()))
                : messages.findByConversationIdOrderById(conversationId).stream().map(ChatMessageResponse::of).toList();
    }

    /**
     * Gửi một tin và nhận câu trả lời dần qua onDelta (trả false khi người đọc đã ngắt). Trả tin cuối của trợ lý,
     * null nếu bị dừng trước khi có chữ nào (khi đó không lưu gì).
     */
    public ChatMessageResponse send(UUID userId, UUID conversationId, String content, UUID questionId, String authorization,
            Predicate<String> onDelta) {
        ChatConversation c = owned(userId, conversationId);
        return c.getMode() == Mode.INTERVIEW ? answer(userId, c, content, questionId, onDelta)
                : ask(userId, c, content.strip(), authorization, onDelta);
    }

    /** Câu hỏi và câu trả lời lưu cùng lúc; AI lỗi thì không lưu gì để người dùng gửi lại không bị lặp tin. */
    private ChatMessageResponse ask(UUID userId, ChatConversation c, String question, String authorization,
            Predicate<String> onDelta) {
        List<ChatMessage> history = messages.findTop10ByConversationIdOrderByIdDesc(c.getId()).reversed();
        AiService.StreamReply reply = aiService.stream(userId, AiFeature.CHAT,
                ChatText.prompt(skills(authorization), history, question), onDelta);
        if (reply.text().isEmpty()) {
            return null;
        }
        Instant now = Instant.now(clock);
        return tx.execute(status -> {
            if (history.isEmpty()) {
                c.setTitle(ChatText.title(question));
                conversations.save(c);
            }
            messages.save(new ChatMessage(c.getId(), Role.USER, question, null, now));
            return ChatMessageResponse.of(
                    messages.save(new ChatMessage(c.getId(), Role.ASSISTANT, reply.text(), reply.tokens(), now)));
        });
    }

    /** Chấm câu hiện tại bằng AI-03 rồi hỏi câu kế; hết câu thì tổng kết luôn. Điểm đã lưu dù người dùng ngắt kết nối. */
    private ChatMessageResponse answer(UUID userId, ChatConversation c, String content, UUID questionId,
            Predicate<String> onDelta) {
        PracticeResponse before = practices.get(userId, c.getPracticeId());
        PracticeQuestionResponse current = before.questions().stream().filter(q -> q.score() == null).findFirst()
                .orElseThrow(() -> new ConflictException("Bạn đã trả lời hết các câu hỏi của buổi luyện này."));
        if (questionId != null && !questionId.equals(current.id())) {
            throw new ConflictException("Câu hỏi này đã được chấm, vui lòng xem câu hiện tại.");
        }
        practices.answer(userId, before.id(), current.id(), content);
        if (before.questions().stream().filter(q -> q.score() == null).count() == 1) {
            try {
                practices.finish(userId, before.id());
            } catch (AiBlockedException e) {
                // Câu cuối đã có điểm; người dùng tổng kết lại bằng POST /me/interview-practices/{id}/finish.
                log.warn("AI-04: chưa tổng kết được phiên {}: {}", before.id(), e.getMessage());
            }
        }
        List<ChatMessageResponse> all = ChatText.interview(practices.get(userId, before.id()));
        // Hai tin mới của trợ lý: nhận xét câu vừa trả lời, rồi câu kế hoặc tổng kết.
        onDelta.test(all.subList(all.size() - 2, all.size()).stream().map(ChatMessageResponse::content)
                .collect(Collectors.joining("\n\n")));
        return all.getLast();
    }

    /** Chỉ tên kỹ năng và điểm, không có thông tin liên hệ. Không đọc được hồ sơ thì vẫn trả lời, chỉ thiếu phần hồ sơ. */
    private List<SkillScore> skills(String authorization) {
        try {
            return profile.skillScores(authorization);
        } catch (ExternalUnavailableException | ResourceNotFoundException e) {
            log.warn("AI-04: trả lời không kèm hồ sơ năng lực: {}", e.getMessage());
            return List.of();
        }
    }

    private ChatConversation owned(UUID userId, UUID conversationId) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hội thoại."));
    }
}
