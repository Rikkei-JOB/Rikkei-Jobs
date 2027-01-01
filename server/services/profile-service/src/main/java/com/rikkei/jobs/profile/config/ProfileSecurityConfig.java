package com.rikkei.jobs.profile.config;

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
 * Chain riêng của profile-service: giống chain mặc định của common-core, thêm trang hồ sơ công khai HS-04
 * mà QR trên CV trỏ tới (người quét không đăng nhập). Chain mặc định nhường chỗ cho bean này.
 */
@Configuration
public class ProfileSecurityConfig {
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
                        .requestMatchers(HttpMethod.POST, "/internal/internships/progress", "/internal/internships/detail").permitAll()
                        // DT-02: job hằng đêm của learning-service không có JWT; mở đúng đường này để khoá nội bộ
                        // (X-Internal-Key) là lớp bảo vệ duy nhất. KHÔNG mở cả /internal/**.
                        .requestMatchers(HttpMethod.POST, "/internal/profiles/*/lms-course-evidence",
                                "/internal/profiles/*/assessment-mentor-skills").permitAll()
                        .requestMatchers(HttpMethod.GET, "/internal/profiles/recruitment-course").permitAll()
                        .requestMatchers(HttpMethod.GET, "/internal/samples/owners/*/cvs/*/pdf").permitAll()
                        // DT-04: learning-service lấy cohort không có JWT; khoá nội bộ (X-Internal-Key) là lớp
                        // bảo vệ duy nhất. Chỉ mở đúng mẫu này, KHÔNG mở cả /internal/**.
                        .requestMatchers(HttpMethod.GET, "/internal/profiles/*/cohort").permitAll()
                        .requestMatchers(HttpMethod.GET, "/profile/public/*", "/profile/public/*/internships/*").permitAll()
                        // Danh mục kỹ năng không nhạy cảm; bảng việc làm công khai cần tên kỹ năng cho khách.
                        .requestMatchers(HttpMethod.GET, "/skills").permitAll()
                        .requestMatchers(SecurityConfig.API_DOCS_PATHS).permitAll()
                        // NT-12: chặn /admin/** ở tầng URL như chain mặc định, để vai trò khác nhận 403 trước khi đọc body.
                        .requestMatchers(SecurityConfig.ADMIN_PATHS).hasRole("ADMIN")
                        .anyRequest().authenticated()
                );
        http.addFilterBefore(new JwtAuthenticationFilter(jwtUtils), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
