package com.rikkei.jobs.identity.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.dto.request.SsoRequest;
import com.rikkei.jobs.identity.dto.response.SsoResponse;
import com.rikkei.jobs.identity.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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

/** Đăng nhập bằng sáu tài khoản mẫu. Chỉ bật khi cấu hình riêng mật khẩu demo. */
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.lms.demo.hash")
public class DemoSsoController {
    private final LmsClient lms;
    private final AuthService auth;
    private final PasswordEncoder encoder;

    @Value("${app.lms.demo.hash}")
    private String passwordHash;

    @Value("${app.lms.demo.admin-hash:}")
    private String adminHash;

    @Getter
    @Setter
    public static class DemoLogin {
        @NotBlank
        @Pattern(regexp = "lms-(sv-00[123]|(mt|st|ad)-001)")
        private String lmsUserId;

        @NotBlank
        @Size(max = 72)
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String password;
    }

    @PostMapping("/auth/demo/sso")
    public SsoResponse login(@Valid @RequestBody DemoLogin request) {
        String requiredHash = "lms-ad-001".equals(request.getLmsUserId()) ? adminHash : passwordHash;
        if (requiredHash.isBlank() || !encoder.matches(request.getPassword(), requiredHash)) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Mật khẩu demo không đúng.");
        }
        // Đổi vé ngay tại backend để vé không xuất hiện trong URL hoặc lịch sử trình duyệt.
        SsoRequest exchange = new SsoRequest();
        exchange.setTicket(lms.issueTicket(request.getLmsUserId()).ticket());
        return auth.sso(exchange);
    }
}
