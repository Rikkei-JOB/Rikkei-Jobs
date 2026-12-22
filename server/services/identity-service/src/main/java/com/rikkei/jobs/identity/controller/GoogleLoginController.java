package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.identity.dto.request.EmployerProfile;
import com.rikkei.jobs.identity.dto.response.LoginResponse;
import com.rikkei.jobs.identity.service.AuthService;
import com.rikkei.jobs.identity.service.GoogleIdentity;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/auth/google")
@RequiredArgsConstructor
public class GoogleLoginController {
    private static final String COOKIE = "__Host-rj-google";
    private final GoogleIdentity google;
    private final AuthService auth;

    public record Options(String clientId, String nonce) {}
    public record Request(@NotBlank @Size(max = 8192) String credential, @Size(max = 128) String password,
                          @Valid EmployerProfile profile) {}

    @GetMapping("/config")
    public Options config(HttpServletResponse response) {
        if (google.clientId().isEmpty()) return new Options("", "");
        String nonce = UUID.randomUUID().toString().replace("-", "");
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, nonce)
                .secure(true).httpOnly(true).sameSite("Strict").path("/").maxAge(300).build().toString());
        return new Options(google.clientId(), nonce);
    }

    @PostMapping(consumes = "application/json")
    public LoginResponse login(@CookieValue(name = COOKIE, required = false) String nonce,
                               @Valid @RequestBody Request request) {
        var verified = google.verify(request.credential(), nonce);
        return auth.loginGoogle(verified, nonce, request.password(), request.profile());
    }
}
