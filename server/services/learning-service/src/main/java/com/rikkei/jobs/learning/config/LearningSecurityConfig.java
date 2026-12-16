package com.rikkei.jobs.learning.config;

import com.rikkei.jobs.common.config.security.config.AccessDeniedExceptionHandler;
import com.rikkei.jobs.common.config.security.config.AuthenticationEntryPointHandler;
import com.rikkei.jobs.common.config.security.config.SecurityConfig;
import com.rikkei.jobs.common.config.security.jwt.JwtAuthenticationFilter;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Chain riêng của learning-service: giống chain mặc định của common-core, thêm đúng một đường API nội bộ DG-03
 * mà profile-service gọi để tính chỉ số năng lực chung. Chain mặc định (có {@code @ConditionalOnMissingBean})
 * nhường chỗ cho bean này; {@code @EnableMethodSecurity} và các bean mặc định vẫn ở common-core SecurityConfig.
 */
@Configuration
public class LearningSecurityConfig {
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtUtils jwtUtils,
                                           AuthenticationEntryPointHandler authenticationEntryPointHandler,
                                           AccessDeniedExceptionHandler accessDeniedExceptionHandler) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPointHandler)
                        .accessDeniedHandler(accessDeniedExceptionHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        // DG-03: profile-service gọi đường này không kèm JWT (người xem hồ sơ công khai không có token
                        // của chủ hồ sơ); mở đúng mẫu này để khoá nội bộ (X-Internal-Key) là lớp bảo vệ duy nhất.
                        // KHÔNG mở cả /internal/** — phần còn lại vẫn authenticated().
                        .requestMatchers(HttpMethod.GET, "/internal/users/*/target-skills").permitAll()
                        .requestMatchers(SecurityConfig.API_DOCS_PATHS).permitAll()
                        // NT-12: chặn /admin/** ở tầng URL như chain mặc định, để vai trò khác nhận 403 trước khi đọc body.
                        .requestMatchers(SecurityConfig.ADMIN_PATHS).hasRole("ADMIN")
                        .anyRequest().authenticated()
                );
        http.addFilterBefore(new JwtAuthenticationFilter(jwtUtils), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
