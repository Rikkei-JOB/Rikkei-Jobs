package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.JobRecommendation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRecommendationRepository extends JpaRepository<JobRecommendation, JobRecommendation.Key> {

    List<JobRecommendation> findByUserIdAndJobIdIn(UUID userId, Collection<UUID> jobIds);
}
