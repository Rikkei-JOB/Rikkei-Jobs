package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.PracticeQuestion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PracticeQuestionRepository extends JpaRepository<PracticeQuestion, UUID> {

    List<PracticeQuestion> findByPracticeIdOrderByOrder(UUID practiceId);

    Optional<PracticeQuestion> findByIdAndPracticeId(UUID id, UUID practiceId);
}
