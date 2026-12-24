package com.rikkei.jobs.common.config.security.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtAuthenticationFilter;
import com.rikkei.jobs.common.config.security.jwt.JwtProperties;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Cấu hình bảo mật mặc định cho mọi service nghiệp vụ: stateless + JWT do identity-service cấp.
 * Service nào cần luật riêng thì tự khai báo bean {@link SecurityFilterChain}, bean ở đây sẽ nhường chỗ.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    /** Tài liệu OpenAPI của service ({@code /<khu>/api-docs}), để Swagger UI ở gateway đọc được mà không cần JWT. */
    public static final String[] API_DOCS_PATHS = {"/*/api-docs", "/*/api-docs/**"};

    /**
     * API quản trị (NT-12): chỉ ADMIN, chặn ngay ở tầng URL để vai trò khác luôn nhận 403,
     * kể cả khi body sai định dạng (@PreAuthorize trên controller chỉ chạy sau khi đọc và kiểm body).
     */
    public static final String[] ADMIN_PATHS = {"/admin/**"};

    @Bean
    @ConditionalOnMissingBean
    public JwtUtils jwtUtils(JwtProperties jwtProperties, org.springframework.core.env.Environment environment) {
        if (environment.matchesProfiles("prod", "production")) {
            var keys = new java.util.ArrayList<>(List.of("JWT_SECRET", "INTERNAL_SERVICE_KEY"));
            if (environment.containsProperty("LMS_SERVICE_KEY") || List.of("identity-service", "learning-service",
                    "assessment-service", "recruitment-service", "profile-service")
                    .contains(environment.getProperty("spring.application.name", ""))) {
                keys.add("LMS_SERVICE_KEY");
            }
            for (String key : keys) {
                String value = environment.getProperty(key, "");
                if (value.isBlank() || value.length() < 32 || value.startsWith("your_super_secret")
                    || value.startsWith("local_development_only") || value.startsWith("test_secret_")) {
                    throw new IllegalStateException("Thiếu khóa riêng cho môi trường triển khai: " + key);
                }
            }
            if (environment.getProperty("LMS_DEV_TICKETS_ENABLED", Boolean.class, false)
                || environment.getProperty("DEV_DATA_ENABLED", Boolean.class, false)) {
                throw new IllegalStateException("Không bật vé dev hoặc tài khoản mặc định trong production");
            }
        }
        if (!"identity-service".equals(environment.getProperty("spring.application.name"))
                && (environment.matchesProfiles("prod", "production")
                || environment.getProperty("SESSION_CHECK_ENABLED", Boolean.class, false))) {
            return new JwtUtils(jwtProperties, com.rikkei.jobs.common.config.security.jwt.SessionVerifier.identity(
                    environment.getRequiredProperty("IDENTITY_SERVICE_URL")));
        }
        return new JwtUtils(jwtProperties);
    }

    @Bean
    @ConditionalOnMissingBean
    public AuthenticationEntryPointHandler authenticationEntryPointHandler(ObjectMapper objectMapper) {
        return new AuthenticationEntryPointHandler(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public AccessDeniedExceptionHandler accessDeniedExceptionHandler(ObjectMapper objectMapper) {
        return new AccessDeniedExceptionHandler(objectMapper);
    }

    /** Người dùng do identity-service quản lý; bean này chỉ để Spring không tạo user mặc định. */
    @Bean
    @ConditionalOnMissingBean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("Người dùng được quản lý bởi identity-service");
        };
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           JwtUtils jwtUtils,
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
                        .requestMatchers(API_DOCS_PATHS).permitAll()
                        .requestMatchers(ADMIN_PATHS).hasRole("ADMIN")
                        .anyRequest().authenticated()
                );

        http.addFilterBefore(new JwtAuthenticationFilter(jwtUtils), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /** Trình duyệt thường đi qua gateway; cấu hình này chỉ cần khi gọi thẳng vào service. */
    @Bean
    @ConditionalOnMissingBean(CorsConfigurationSource.class)
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("http://localhost:*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
