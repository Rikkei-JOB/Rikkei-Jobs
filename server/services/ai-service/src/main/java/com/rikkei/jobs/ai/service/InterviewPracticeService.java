package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.CompanyMatchClient.JobInfo;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import com.rikkei.jobs.ai.dto.response.PracticeQuestionResponse;
import com.rikkei.jobs.ai.dto.response.PracticeResponse;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.InterviewPractice;
import com.rikkei.jobs.ai.entity.InterviewPractice.Status;
import com.rikkei.jobs.ai.entity.PracticeQuestion;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.repository.InterviewPracticeRepository;
import com.rikkei.jobs.ai.repository.PracticeQuestionRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI-03: luyện phỏng vấn theo JD. Phiên giữ lại làm lịch sử.
 * Lời gọi HTTP (company-service, AI) chạy ngoài transaction; chỉ bước ghi phiên + 5 câu nằm chung một transaction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterviewPracticeService {

    static final String BAD_FORMAT_MESSAGE = "AI trả kết quả không đúng định dạng, vui lòng thử lại.";
    private static final String ALREADY_GRADED = "Câu hỏi này đã được chấm.";
    private static final String ALREADY_DONE = "Phiên luyện phỏng vấn đã kết thúc.";

    private final CompanyMatchClient company;
    private final AiService aiService;
    private final InterviewPracticeRepository practices;
    private final PracticeQuestionRepository questions;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** Đang có phiên dở với JD này thì trả lại phiên đó, không sinh câu mới (đỡ tốn lượt AI). */
    public PracticeResponse start(UUID userId, UUID jobId, String authorization) {
        Optional<InterviewPractice> open = practices.findFirstByUserIdAndJobIdAndStatus(userId, jobId, Status.IN_PROGRESS);
        if (open.isPresent()) {
            return detail(open.get());
        }
        JobInfo job = company.job(jobId);
        List<PracticeText.Generated> generated = generate(userId, job, authorization);

        return tx.execute(status -> {
            InterviewPractice p = new InterviewPractice();
            p.setUserId(userId);
            p.setJobId(jobId);
            p.setJobTitle(job.title());
            p.setStatus(Status.IN_PROGRESS);
            p.setCreatedAt(Instant.now(clock));
            practices.save(p);
            return PracticeResponse.of(p, saveQuestions(p.getId(), generated).stream().map(PracticeQuestionResponse::of).toList());
        });
    }

    /** Bỏ 5 câu cũ của phiên đang dở và hỏi 5 câu mới. Sinh câu mới xong mới xoá, nên AI lỗi hay hết lượt thì phiên giữ nguyên. */
    public void restart(UUID userId, UUID practiceId, String authorization) {
        InterviewPractice p = openPractice(userId, practiceId);
        List<PracticeText.Generated> generated = generate(userId, company.job(p.getJobId()), authorization);
        tx.executeWithoutResult(status -> {
            // Update trước để khoá dòng phiên: hai lần bấm cùng lúc chạy lần lượt.
            if (practices.restart(practiceId, Instant.now(clock)) == 0) {
                throw new ConflictException(ALREADY_DONE);
            }
            questions.deleteByPractice(practiceId);
            saveQuestions(practiceId, generated);
        });
    }

    private List<PracticeText.Generated> generate(UUID userId, JobInfo job, String authorization) {
        List<SkillMatch> skills = company.skillMatches(job.id(), authorization);
        return askJson(userId, PracticeText.questionsPrompt(job, skills), PracticeText::parseQuestions);
    }

    private List<PracticeQuestion> saveQuestions(UUID practiceId, List<PracticeText.Generated> generated) {
        List<PracticeQuestion> rows = new ArrayList<>();
        for (int i = 0; i < generated.size(); i++) {
            PracticeQuestion q = new PracticeQuestion();
            q.setPracticeId(practiceId);
            q.setOrder(i + 1);
            q.setType(generated.get(i).type());
            q.setQuestion(generated.get(i).question());
            rows.add(q);
        }
        return questions.saveAll(rows);
    }

    /** Mỗi câu chấm một lần: đã có điểm thì 409, để không tốn lượt AI chấm lại. */
    public PracticeQuestionResponse answer(UUID userId, UUID practiceId, UUID questionId, String answer) {
        openPractice(userId, practiceId);
        PracticeQuestion q = questions.findByIdAndPracticeId(questionId, practiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy câu hỏi."));
        if (q.getScore() != null) {
            throw new ConflictException(ALREADY_GRADED);
        }
        String text = answer.strip();
        PracticeText.Grade grade = askJson(userId, PracticeText.gradePrompt(q, text), PracticeText::parseGrade);
        // Hai request (trang luyện và trợ lý AI-04) cùng chấm một câu: giữ điểm của request ghi trước.
        if (questions.grade(questionId, text, grade.score(), grade.feedback(), grade.suggestion()) == 0) {
            throw new ConflictException(ALREADY_GRADED);
        }
        q.setAnswer(text);
        q.setScore(grade.score());
        q.setFeedback(grade.feedback());
        q.setSuggestion(grade.suggestion());
        return PracticeQuestionResponse.of(q);
    }

    public PracticeResponse finish(UUID userId, UUID practiceId) {
        InterviewPractice p = openPractice(userId, practiceId);
        List<PracticeQuestion> all = questions.findByPracticeIdOrderByOrder(practiceId);
        if (all.stream().anyMatch(q -> q.getScore() == null)) {
            throw new BadRequestException("Bạn cần trả lời hết các câu hỏi trước khi kết thúc.");
        }
        String summary = aiService.call(userId, AiFeature.PRACTICE, PracticeText.summaryPrompt(p.getJobTitle(), all)).text();
        double average = all.stream().mapToInt(PracticeQuestion::getScore).average().orElse(0);
        p.setOverallScore(BigDecimal.valueOf(average).setScale(1, RoundingMode.HALF_UP));
        p.setSummary(PracticeText.cleanSummary(summary));
        p.setStatus(Status.DONE);
        return PracticeResponse.of(practices.save(p), all.stream().map(PracticeQuestionResponse::of).toList());
    }

    /** Mới nhất trước, không kèm câu hỏi. */
    public List<PracticeResponse> history(UUID userId) {
        return practices.findByUserIdOrderByCreatedAtDesc(userId).stream().map(p -> PracticeResponse.of(p, List.of())).toList();
    }

    public PracticeResponse get(UUID userId, UUID practiceId) {
        return detail(owned(userId, practiceId));
    }

    /** Mô hình trả sai schema thì hỏi lại đúng 1 lần; vẫn sai thì 503 AI_BAD_FORMAT, không ghi gì vào DB. */
    private <T> T askJson(UUID userId, String prompt, Function<String, Optional<T>> parser) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            Optional<T> parsed = parser.apply(aiService.call(userId, AiFeature.PRACTICE, prompt).text());
            if (parsed.isPresent()) {
                return parsed.get();
            }
            log.warn("AI-03: mô hình trả sai định dạng JSON (lần {})", attempt);
        }
        throw new AiBlockedException(HttpStatus.SERVICE_UNAVAILABLE, "AI_BAD_FORMAT", BAD_FORMAT_MESSAGE);
    }

    private PracticeResponse detail(InterviewPractice p) {
        return PracticeResponse.of(p, questions.findByPracticeIdOrderByOrder(p.getId()).stream()
                .map(PracticeQuestionResponse::of).toList());
    }

    private InterviewPractice owned(UUID userId, UUID practiceId) {
        return practices.findByIdAndUserId(practiceId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiên luyện phỏng vấn."));
    }

    private InterviewPractice openPractice(UUID userId, UUID practiceId) {
        InterviewPractice p = owned(userId, practiceId);
        if (p.getStatus() == Status.DONE) {
            throw new ConflictException(ALREADY_DONE);
        }
        return p;
    }
}
