package com.rikkei.jobs.recruitment.controller;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.service.CompanyGoogleConnectionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/recruitment/companies/me/integrations/google")
@RequiredArgsConstructor @PreAuthorize(Roles.HR)
public class HrGoogleConnectionController {
    private final CompanyGoogleConnectionService connections;
    @GetMapping public CompanyGoogleConnectionService.ConnectionView get(@AuthenticationPrincipal AuthPrincipal actor){return connections.status(actor);}
    @PostMapping("/authorize") public CompanyGoogleConnectionService.AuthorizationView authorize(@AuthenticationPrincipal AuthPrincipal actor,
        @Valid @RequestBody CompanyGoogleConnectionService.AuthorizeRequest request){return connections.authorize(actor,request);}
    @PostMapping("/complete") public CompanyGoogleConnectionService.ConnectionView complete(@AuthenticationPrincipal AuthPrincipal actor,
        @Valid @RequestBody CompanyGoogleConnectionService.CompleteRequest request){return connections.complete(actor,request);}
    @DeleteMapping @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void disconnect(@AuthenticationPrincipal AuthPrincipal actor,@Valid @RequestBody CompanyGoogleConnectionService.DisconnectRequest request){connections.disconnect(actor,request);}
}
