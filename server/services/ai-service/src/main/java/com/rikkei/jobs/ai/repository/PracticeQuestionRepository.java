package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.PracticeQuestion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface PracticeQuestionRepository extends JpaRepository<PracticeQuestion, UUID> {

    List<PracticeQuestion> findByPracticeIdOrderByOrder(UUID practiceId);

    Optional<PracticeQuestion> findByIdAndPracticeId(UUID id, UUID practiceId);

    /** Ghi điểm nếu câu chưa có điểm. Trả 0 nếu một request khác đã chấm trước. */
    @Transactional
    @Modifying
    @Query("update PracticeQuestion q set q.answer = :answer, q.score = :score, q.feedback = :feedback, "
            + "q.suggestion = :suggestion where q.id = :id and q.score is null")
    int grade(@Param("id") UUID id, @Param("answer") String answer, @Param("score") int score,
            @Param("feedback") String feedback, @Param("suggestion") String suggestion);

    @Modifying
    @Query("delete from PracticeQuestion q where q.practiceId = :practiceId")
    void deleteByPractice(@Param("practiceId") UUID practiceId);
}
