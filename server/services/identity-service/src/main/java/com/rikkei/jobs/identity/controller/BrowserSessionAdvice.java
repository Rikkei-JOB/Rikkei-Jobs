package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.identity.service.LoginSession;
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


/** Same-origin HTTPS clients receive a non-authorizing session reference, never a readable JWT. */
@RestControllerAdvice(assignableTypes = {GoogleLoginController.class, AuthController.class, DemoSsoController.class})
@RequiredArgsConstructor
public class BrowserSessionAdvice implements ResponseBodyAdvice<Object> {
    private final LoginSession login;
    private final SessionController cookies;

    @Override
    public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter method, MediaType type,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        response.getHeaders().setCacheControl("no-store");
        var grant = login.issued();
        if (grant == null || !(body instanceof LoginResponse || body instanceof SsoResponse
                || body instanceof ChangePasswordResponse)) return body;
        cookies.write(response.getHeaders(), grant);
        if (grant.web()) {
            if (body instanceof LoginResponse result) result.setAccessToken(grant.reference());
            if (body instanceof SsoResponse result) result.setAccessToken(grant.reference());
            if (body instanceof ChangePasswordResponse result)
                return new ChangePasswordResponse(result.message(), grant.reference());
        }
        return body;
    }
}
