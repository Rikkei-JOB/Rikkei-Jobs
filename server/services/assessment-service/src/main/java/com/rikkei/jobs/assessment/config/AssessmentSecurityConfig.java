package com.rikkei.jobs.assessment.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.repository.EvaluationLinkRepository;
import com.rikkei.jobs.common.config.security.config.AccessDeniedExceptionHandler;
import com.rikkei.jobs.common.config.security.config.AuthenticationEntryPointHandler;
import com.rikkei.jobs.common.config.security.config.SecurityConfig;
import com.rikkei.jobs.common.config.security.jwt.JwtAuthenticationFilter;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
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
      AccessDeniedExceptionHandler accessDeniedExceptionHandler,
      ObjectMapper json,
      EvaluationLinkRepository evaluationLinks,
      @Value("${app.evaluation.session-secret:${EVALUATION_SESSION_SECRET:}}") String evaluationSecret,
      @Value("${app.evaluation.service-key:${PM_EVALUATION_SERVICE_KEY:${LMS_SERVICE_KEY:}}}") String pmKey)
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
                    .requestMatchers(HttpMethod.POST, "/integrations/pm/evaluation-links", "/evaluate/redeem")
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
    http.addFilterBefore(new EvaluationLinkRequestFilter(evaluationSecret, evaluationLinks, json, pmKey),
        UsernamePasswordAuthenticationFilter.class);
    http.addFilterAfter(new JwtAuthenticationFilter(jwtUtils) {
      @Override
      protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getAttribute(EvaluationLinkRequestFilter.SCOPED_SESSION) != null;
      }
    }, EvaluationLinkRequestFilter.class);
    return http.build();
  }
}
