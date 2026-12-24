package com.rikkei.jobs.identity.config.security.jwt;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.UserRepository;
import com.rikkei.jobs.identity.service.SessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Xác thực JWT và áp luật must_change_password: khi cờ còn bật, mọi API ngoài /auth/** trả 403 MUST_CHANGE_PASSWORD.
 */
@RequiredArgsConstructor
public class IdentityJwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtUtils jwtUtils;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final SessionService sessions;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String jwt = parseJwt(request);
        if (jwt != null && !jwt.startsWith("web-") && !jwt.startsWith("api-") && jwtUtils.validateJwtToken(jwt, request)) {
            AuthPrincipal principal = jwtUtils.getPrincipalFromJwtToken(jwt);
            Optional<User> user = userRepository.findById(principal.getUserId());
            if (user.isPresent()) {
                // Khoá bởi cán bộ có hiệu lực ngay với token đã cấp, trên mọi đường dẫn kể cả /auth/**.
                if (user.get().isLoginBlocked()) {
                    writeAccountDisabled(response);
                    return;
                }
                User current = user.get();
                if ((request.getAttribute("sessionId") instanceof java.util.UUID sid && !sessions.active(sid, current.getId()))
                        || !Long.valueOf(current.getSessionVersion()).equals(request.getAttribute("sessionVersion"))
                        || current.getRole() != principal.getRole()
                        || !java.util.Objects.equals(current.getCompanyId(), principal.getCompanyId())) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    objectMapper.writeValue(response.getWriter(), ErrorResponse.of("UNAUTHORIZED", "Phiên đã hết hạn"));
                    return;
                }
                if (Boolean.TRUE.equals(current.getMustChangePassword()) && !isAuthEndpoint(request)) {
                    writeMustChangePassword(response);
                    return;
                }
                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + principal.getRole().name())));
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
    }

    private String parseJwt(HttpServletRequest request) {
        String headerAuth = request.getHeader("Authorization");
        if (StringUtils.hasText(headerAuth) && headerAuth.startsWith("Bearer ")) {
            return headerAuth.substring(7);
        }
        return null;
    }

    private boolean isAuthEndpoint(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/auth/") && !path.equals("/auth/session/status");
    }

    private void writeAccountDisabled(HttpServletResponse response) throws IOException {
        ErrorCode code = ErrorCode.ACCOUNT_DISABLED;
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(code.name(), code.defaultMessage()));
    }

    private void writeMustChangePassword(HttpServletResponse response) throws IOException {
        ErrorCode code = ErrorCode.MUST_CHANGE_PASSWORD;
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(code.name(), code.defaultMessage()));
    }
}
