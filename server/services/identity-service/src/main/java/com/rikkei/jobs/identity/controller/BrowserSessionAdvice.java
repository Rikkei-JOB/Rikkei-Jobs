package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.security.jwt.JwtProperties;
import com.rikkei.jobs.identity.dto.response.ChangePasswordResponse;
import com.rikkei.jobs.identity.dto.response.LoginResponse;
import com.rikkei.jobs.identity.dto.response.SsoResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.time.Duration;
import java.util.UUID;

/** Same-origin HTTPS clients receive a non-authorizing session reference, never a readable JWT. */
@RestControllerAdvice(assignableTypes = {GoogleLoginController.class, AuthController.class, DemoSsoController.class})
@RequiredArgsConstructor
public class BrowserSessionAdvice implements ResponseBodyAdvice<Object> {
    private final JwtProperties properties;

    @Override
    public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter method, MediaType type,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        response.getHeaders().setCacheControl("no-store");
        if (!"1".equals(request.getHeaders().getFirst("X-Web-Session"))) return body;

        String reference = "web-" + UUID.randomUUID();
        String jwt;
        if (body instanceof LoginResponse login) {
            jwt = login.getAccessToken();
            login.setAccessToken(reference);
        } else if (body instanceof SsoResponse sso) {
            jwt = sso.getAccessToken();
            sso.setAccessToken(reference);
        } else if (body instanceof ChangePasswordResponse change) {
            jwt = change.accessToken();
            body = new ChangePasswordResponse(change.message(), reference);
        } else {
            return body;
        }
        ResponseCookie cookie = ResponseCookie.from("__Host-rikkei", reference + "." + jwt)
                .secure(true).httpOnly(true).sameSite("Lax").path("/")
                .maxAge(Duration.ofMillis(properties.getExpirationMs())).build();
        response.getHeaders().add(HttpHeaders.SET_COOKIE, cookie.toString());
        return body;
    }
}
