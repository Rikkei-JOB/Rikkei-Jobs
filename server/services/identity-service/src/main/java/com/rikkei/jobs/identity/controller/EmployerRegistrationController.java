package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.dto.request.EmployerProfile;
import com.rikkei.jobs.identity.service.GoogleHrReviews;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@RestController
@RequiredArgsConstructor
public class EmployerRegistrationController {
    private final GoogleHrReviews reviews;

    public record Registration(@NotBlank @Email @Size(max=255) String email,
            @NotBlank @Size(min=8,max=72) @Pattern(regexp="^(?=.*\\p{L})(?=.*[0-9]).+$") String password,
            @NotNull @Size(max=72) String confirmPassword, @Valid @NotNull EmployerProfile profile) {}

    @PostMapping("/auth/register-hr")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void register(@Valid @RequestBody Registration req) {
        if (!req.password().equals(req.confirmPassword()) || req.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(ErrorCode.REGISTRATION_INVALID);
        }
        reviews.register(req.email().trim().toLowerCase(Locale.ROOT), req.password(), req.profile());
    }
}
