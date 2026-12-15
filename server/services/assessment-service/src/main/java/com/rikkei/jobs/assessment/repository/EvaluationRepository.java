package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EvaluationRepository extends JpaRepository<Evaluation, UUID> {

    List<Evaluation> findByUserIdAndStatusOrderBySubmittedAtDesc(UUID userId, EvaluationStatus status);

    /** Mẫu đã có phiếu (nháp hoặc đã nộp) thì không đổi được tiêu chí: điểm của phiếu trỏ tới id tiêu chí. */
    boolean existsByTemplateId(UUID templateId);

    Optional<Evaluation> findByUserIdAndInternshipBatchKeyAndMentorId(UUID userId, UUID batchId, UUID mentorId);

    Optional<Evaluation> findByInterviewRoundIdAndMentorId(UUID interviewRoundId, UUID mentorId);

    List<Evaluation> findByMentorIdAndContext(UUID mentorId, EvaluationContext context);

    /** SELECT ... FOR UPDATE: hai lần submit đồng thời chạy lần lượt. Chỉ gọi trong transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Evaluation e where e.id = :id")
    Optional<Evaluation> findForUpdateById(@Param("id") UUID id);
}
