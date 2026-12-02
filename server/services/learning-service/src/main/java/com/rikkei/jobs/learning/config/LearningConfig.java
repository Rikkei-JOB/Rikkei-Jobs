package com.rikkei.jobs.learning.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Cấu hình Spring của learning-service: bật nạp AppProperties từ tiền tố app.*. */
@Configuration
@EnableConfigurationProperties(AppProperties.class)
public class LearningConfig {
}
