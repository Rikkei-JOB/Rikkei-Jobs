package com.rikkei.jobs.identity.config.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Bảo vệ /internal/** bằng khoá dịch vụ nội bộ (header X-Internal-Key). Gateway không định tuyến /internal/**,
 * nên khoá này là lớp chặn duy nhất. Khoá cấu hình rỗng thì từ chối mọi request (đóng, không mở).
 */
@RequiredArgsConstructor
public class InternalKeyFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Internal-Key";
    private static final String CODE = "INVALID_SERVICE_KEY";
    private static final String MESSAGE = "Thiếu hoặc sai khoá dịch vụ nội bộ";

    /** Mẫu đường dẫn duy nhất của API nội bộ; IdentitySecurityConfig dùng lại để khỏi lệch nhau. */
    public static final String INTERNAL_PATTERN = "/internal/**";
    private static final AntPathRequestMatcher INTERNAL_PATH = new AntPathRequestMatcher(INTERNAL_PATTERN);

    private static final AntPathRequestMatcher EVALUATION_PATH =
            new AntPathRequestMatcher("/internal/evaluation-identities/**");

    private final String serviceKey;
    private final String evaluationKey;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Dùng đúng matcher như authorizeHttpRequests (đường dẫn đã giải mã) để "/%69nternal/..." không lọt qua.
        return !INTERNAL_PATH.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        String expected = EVALUATION_PATH.matches(request) ? evaluationKey : serviceKey;
        boolean valid = expected != null && !expected.isBlank() && provided != null
                && MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
                        expected.getBytes(StandardCharsets.UTF_8));
        if (!valid) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), ErrorResponse.of(CODE, MESSAGE));
            return;
        }
        chain.doFilter(request, response);
    }
}
