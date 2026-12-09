package com.rikkei.jobs.assessment.config;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cung cấp {@link Clock} UTC dùng chung để các service tính thời gian có thể kiểm thử được. */
@Configuration
public class AssessmentClockConfig {

    @Bean
    @ConditionalOnMissingBean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
