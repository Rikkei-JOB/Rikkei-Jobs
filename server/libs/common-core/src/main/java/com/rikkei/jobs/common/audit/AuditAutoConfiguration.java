package com.rikkei.jobs.common.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * NT-09: bật nhật ký thao tác cho mọi service servlet có DataSource. Tắt bằng {@code APP_AUDIT_ENABLED=false}.
 */
@AutoConfiguration(after = {DataSourceAutoConfiguration.class, JacksonAutoConfiguration.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(JdbcTemplate.class)
@ConditionalOnBean(DataSource.class)
@ConditionalOnProperty(prefix = "app.audit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AuditAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AuditLogWriter auditLogWriter(DataSource dataSource) {
        return new AuditLogWriter(dataSource);
    }

    @Bean
    @ConditionalOnMissingBean
    public AuditLogFilter auditLogFilter(AuditLogWriter writer, ObjectProvider<ObjectMapper> mapper, Environment environment) {
        return new AuditLogFilter(writer, mapper.getIfAvailable(ObjectMapper::new),
                environment.getProperty("spring.application.name", "unknown-service"));
    }
}
