package com.rikkei.jobs.identity.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.dto.request.SsoRequest;
import com.rikkei.jobs.identity.dto.response.SsoResponse;
import com.rikkei.jobs.identity.service.AuthService;
import com.rikkei.jobs.identity.service.SampleDirectory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Đăng nhập theo mã LMS. Chỉ bật khi cấu hình riêng mật khẩu demo. */
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.lms.demo.hash")
public class DemoSsoController {
    private final LmsClient lms;
    private final AuthService auth;
    private final PasswordEncoder encoder;
    private final SampleDirectory directory;

    @Value("${app.lms.demo.staff-hash:}")
    private String staffHash;

    @Value("${app.lms.demo.hash}")
    private String passwordHash;

    @Value("${app.lms.demo.admin-hash:}")
    private String adminHash;

    @Getter
    @Setter
    public static class DemoLogin {
        @NotBlank
        @Size(max = 100)
        private String lmsUserId;

        @NotBlank
        @Size(max = 72)
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String password;
    }

    @PostMapping("/auth/demo/sso")
    public SsoResponse login(@Valid @RequestBody DemoLogin request) {
        String id = request.getLmsUserId();
        Role legacy = SampleDirectory.legacyRole(id);
        if (legacy == null && !directory.enabled()) throw new BadRequestException("Mã LMS không hợp lệ.");
        Role role = legacy != null ? legacy : directory.lookup(id)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS)).role();
        // The original six keep their existing credentials.
        boolean staff = role == Role.STAFF && legacy == null;
        String requiredHash = role == Role.ADMIN ? adminHash : staff ? staffHash : passwordHash;
        String password = request.getPassword();
        if (requiredHash.isBlank() || !encoder.matches(password, requiredHash)
                || ((role == Role.ADMIN || staff) && encoder.matches(password, passwordHash))
                || (role == Role.ADMIN && !staffHash.isBlank() && encoder.matches(password, staffHash))) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        // Đổi vé ngay tại backend để vé không xuất hiện trong URL hoặc lịch sử trình duyệt.
        SsoRequest exchange = new SsoRequest();
        exchange.setTicket((directory.enabled() ? lms.issueProtectedTicket(id, role) : lms.issueTicket(id)).ticket());
        return auth.sso(exchange);
    }
}
