package com.rikkei.jobs.learning.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Cấu hình Spring của learning-service: bật nạp AppProperties từ tiền tố app.*. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(AppProperties.class)
public class LearningConfig {
}
