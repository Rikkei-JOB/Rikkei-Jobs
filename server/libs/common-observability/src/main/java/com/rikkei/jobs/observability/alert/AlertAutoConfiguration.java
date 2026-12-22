package com.rikkei.jobs.observability.alert;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * NT-09: tạo {@link AlertNotifier} cho mọi ứng dụng web có thư viện này (8 service và gateway),
 * và gắn bộ lọc 5xx cho service servlet. Gateway (WebFlux) tự gắn bộ lọc riêng của nó.
 */
@AutoConfiguration
@ConditionalOnWebApplication
@EnableConfigurationProperties(AlertProperties.class)
public class AlertAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AlertNotifier alertNotifier(AlertProperties properties, Environment environment) {
        return new AlertNotifier(properties, environment.getProperty("spring.application.name"));
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "jakarta.servlet.Filter")
    static class ServletAlertConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public AlertServletFilter alertServletFilter(AlertNotifier notifier) {
            return new AlertServletFilter(notifier);
        }
    }
}
