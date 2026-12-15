package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.dto.response.MentorEvaluationRoundResponse;
import com.rikkei.jobs.recruitment.entity.InterviewRound;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InterviewRoundRepository extends JpaRepository<InterviewRound, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from InterviewRound r where r.id=:id")
    Optional<InterviewRound> findForUpdate(@Param("id") UUID id);
    List<InterviewRound> findByApplicationIdOrderByRoundNoAsc(UUID applicationId);
    Optional<InterviewRound> findByIdAndApplicationId(UUID id, UUID applicationId);
    @Query("select r.applicationId from InterviewRound r where r.id = :id")
    Optional<UUID> findApplicationIdByRoundId(@Param("id") UUID id);
    Page<InterviewRound> findByInterviewerEmailIgnoreCase(String interviewerEmail, Pageable pageable);
    @Query("""
        select new com.rikkei.jobs.recruitment.dto.response.MentorEvaluationRoundResponse(
            r.id, a.userId, r.roundNo, r.name, a.jobTitle, a.companyName, r.scheduledAt)
        from InterviewRound r join Application a on a.id = r.applicationId
        where lower(r.interviewerEmail) = lower(:email)
        order by r.createdAt desc, r.id
        """)
    List<MentorEvaluationRoundResponse> findForEvaluation(@Param("email") String email);
    @Query("select coalesce(max(r.roundNo), 0) from InterviewRound r where r.applicationId = :applicationId")
    int maxRoundNo(@Param("applicationId") UUID applicationId);
}
