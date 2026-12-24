package com.rikkei.jobs.company.repository;

import com.rikkei.jobs.company.entity.JobView;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobViewRepository extends JpaRepository<JobView, UUID> {

    long countByJobId(UUID jobId);
}
