package com.rikkei.jobs.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.company")
public class CompanyProperties {

    private String baseUrl = "http://localhost:8085";
}
