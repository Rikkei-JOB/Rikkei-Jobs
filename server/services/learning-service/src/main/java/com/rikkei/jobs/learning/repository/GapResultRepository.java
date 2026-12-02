package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.GapResultId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GapResultRepository extends JpaRepository<GapResult, GapResultId> {
}
