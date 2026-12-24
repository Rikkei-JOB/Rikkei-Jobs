package com.rikkei.jobs.assessment.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.repository.EvaluationLinkRepository;
import com.rikkei.jobs.common.config.security.jwt.EvaluationSessionJwt;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public final class EvaluationLinkRequestFilter extends OncePerRequestFilter {
    public static final String PM_SERVICE_AUTHORIZED = "assessment.evaluationLink.pmServiceAuthorized";
    static final String SCOPED_SESSION = EvaluationLinkRequestFilter.class.getName();
    private static final String ISSUE = "/integrations/pm/evaluation-links";
    private static final String REDEEM = "/evaluate/redeem";

    private final EvaluationSessionJwt verifier;
    private final EvaluationLinkRepository links;
    private final ObjectMapper json;
    private final String serviceKey;

    EvaluationLinkRequestFilter(String sessionSecret, EvaluationLinkRepository links, ObjectMapper json, String serviceKey) {
        this.verifier = sessionSecret.isBlank() ? null : new EvaluationSessionJwt(sessionSecret);
        this.links = links;
        this.json = json;
        this.serviceKey = serviceKey;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();
        if ("POST".equals(method) && (ISSUE.equals(path) || REDEEM.equals(path))) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            if (ISSUE.equals(path)) {
                if (!authorizedService(request.getHeader("X-Service-Key"))) {
                    unauthorized(response, "INVALID_SERVICE_KEY", "Thiếu hoặc sai X-Service-Key");
                    return;
                }
                request.setAttribute(PM_SERVICE_AUTHORIZED, Boolean.TRUE);
            }
        }

        EvaluationSessionJwt.Session session = scopedSession(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (session != null) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            String formPath = "/evaluations/" + session.evaluationId();
            boolean permitted = (formPath.equals(path) && ("GET".equals(method) || "PUT".equals(method)))
                    || ((formPath + "/submit").equals(path) && "POST".equals(method));
            if (!permitted || !links.isActive(session.linkId(), session.evaluationId(), Instant.now())) {
                unauthorized(response, "INVALID_EVALUATION_SESSION", "Phiên không có quyền truy cập phiếu này");
                return;
            }
            var principal = new Principal(session);
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    principal, null, List.of(new SimpleGrantedAuthority("ROLE_MENTOR"))));
            request.setAttribute(SCOPED_SESSION, Boolean.TRUE);
        }
        chain.doFilter(request, response);
    }

    private EvaluationSessionJwt.Session scopedSession(String authorization) {
        if (verifier == null || authorization == null || !authorization.startsWith("Bearer ")) {
            return null;
        }
        try {
            return verifier.verify(authorization.substring(7));
        } catch (JwtException | IllegalArgumentException | NullPointerException ex) {
            return null;
        }
    }

    private boolean authorizedService(String supplied) {
        return !serviceKey.isBlank() && supplied != null && MessageDigest.isEqual(
                serviceKey.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    private void unauthorized(HttpServletResponse response, String code, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        json.writeValue(response.getOutputStream(), ErrorResponse.of(code, message));
    }

    public static final class Principal extends AuthPrincipal {
        Principal(EvaluationSessionJwt.Session session) {
            super(session.mentorId(), Role.MENTOR, null);
        }
    }
}
