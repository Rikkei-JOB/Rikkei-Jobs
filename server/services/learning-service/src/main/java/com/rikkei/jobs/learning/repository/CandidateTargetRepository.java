package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.CandidateTarget;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CandidateTargetRepository extends JpaRepository<CandidateTarget, UUID> {
}
