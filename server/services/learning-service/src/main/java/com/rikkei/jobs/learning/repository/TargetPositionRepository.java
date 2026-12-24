package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.TargetPosition;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TargetPositionRepository extends JpaRepository<TargetPosition, UUID> {
}
