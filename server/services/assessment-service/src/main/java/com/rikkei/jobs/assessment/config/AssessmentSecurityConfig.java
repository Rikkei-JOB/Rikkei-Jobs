package com.rikkei.jobs.assessment.config;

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

/** Stateless JWT security with a service-key protected feedback endpoint. */
@Configuration
public class AssessmentSecurityConfig {
  @Bean
  public SecurityFilterChain filterChain(
      HttpSecurity http,
      JwtUtils jwtUtils,
      AuthenticationEntryPointHandler authenticationEntryPointHandler,
      AccessDeniedExceptionHandler accessDeniedExceptionHandler)
      throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(
            exception ->
                exception
                    .authenticationEntryPoint(authenticationEntryPointHandler)
                    .accessDeniedHandler(accessDeniedExceptionHandler))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                    .permitAll()
                    .requestMatchers(
                        "/actuator/health/**", "/actuator/info", "/actuator/prometheus")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/internal/internships/feedback")
                    .permitAll()
                    .requestMatchers(SecurityConfig.API_DOCS_PATHS)
                    .permitAll()
                    // NT-12: chặn /admin/** ở tầng URL như chain mặc định, để vai trò khác nhận 403
                    // trước khi đọc body.
                    .requestMatchers(SecurityConfig.ADMIN_PATHS)
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated());
    http.addFilterBefore(
        new JwtAuthenticationFilter(jwtUtils), UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }
}
