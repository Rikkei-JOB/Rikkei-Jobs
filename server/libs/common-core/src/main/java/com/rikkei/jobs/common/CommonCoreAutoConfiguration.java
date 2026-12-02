package com.rikkei.jobs.common;

import com.rikkei.jobs.common.config.web.ResponseTimeFilter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import com.rikkei.jobs.common.config.exception.GlobalExceptionHandler;
import com.rikkei.jobs.common.config.openapi.OpenApiConfig;
import com.rikkei.jobs.common.config.security.config.SecurityConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;

/** Đăng ký xử lý lỗi chung, bảo mật JWT, tài liệu OpenAPI và đo thời gian phản hồi cho mọi service có common-core. */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import({GlobalExceptionHandler.class, SecurityConfig.class, OpenApiConfig.class})
public class CommonCoreAutoConfiguration {

    /** NT-16: header X-Response-Time và log request chậm cho mọi service servlet. */
    @Bean
    @ConditionalOnMissingBean
    public ResponseTimeFilter responseTimeFilter() {
        return new ResponseTimeFilter();
    }
}
