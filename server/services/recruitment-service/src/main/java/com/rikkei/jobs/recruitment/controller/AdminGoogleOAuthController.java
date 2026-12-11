package com.rikkei.jobs.recruitment.controller;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.service.GoogleOAuthSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/recruitment/admin/integrations/google-oauth")
@RequiredArgsConstructor @PreAuthorize(Roles.ADMIN)
public class AdminGoogleOAuthController {
    private final GoogleOAuthSettingsService settings;
    @GetMapping public GoogleOAuthSettingsService.SettingsView get(@AuthenticationPrincipal AuthPrincipal actor){return settings.get(actor);}
    @PutMapping public GoogleOAuthSettingsService.SettingsView update(@AuthenticationPrincipal AuthPrincipal actor,
        @Valid @RequestBody GoogleOAuthSettingsService.UpdateSettings request){return settings.update(actor,request);}
}
