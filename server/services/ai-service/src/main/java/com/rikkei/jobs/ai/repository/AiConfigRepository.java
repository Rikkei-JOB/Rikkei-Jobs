package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.AiConfig;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiConfigRepository extends JpaRepository<AiConfig, Short> {
}
