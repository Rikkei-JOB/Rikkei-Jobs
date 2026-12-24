package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.recruitment.dto.request.CreateInvitationRequest;
import com.rikkei.jobs.recruitment.dto.request.InvitabilityRequest;
import com.rikkei.jobs.recruitment.dto.response.InvitabilityResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationCreatedResponse;
import com.rikkei.jobs.recruitment.service.InvitationService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * DN-03: company-service hỏi "người này có hợp không" rồi gọi sang đây; recruitment trả lời
 * "có được phép làm phiền không". Mọi hạn mức bảo vệ ứng viên đều là phép đếm trên bảng lời mời,
 * nên chúng sống cạnh bảng đó chứ không nằm ở company-service.
 */
@RestController
@RequestMapping("/internal/invitations")
public class InternalInvitationController {

    private final InvitationService invitations;
    private final String key;

    public InternalInvitationController(InvitationService invitations,
        @Value("${app.recruitment.internal-service-key:}") String key) {
        this.invitations = invitations;
        this.key = key;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('HR','STAFF')")
    public InvitationCreatedResponse create(@RequestBody CreateInvitationRequest request,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        verify(provided);
        if (request.jobId() == null || request.userId() == null || request.companyId() == null) {
            throw new BadRequestException("Thiếu jobId, userId hoặc companyId");
        }
        return invitations.create(request);
    }

    @PostMapping("/invitability")
    @PreAuthorize("hasAnyRole('HR','STAFF')")
    public InvitabilityResponse invitability(@RequestBody InvitabilityRequest request,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        verify(provided);
        if (request.jobId() == null || request.companyId() == null) {
            throw new BadRequestException("Thiếu jobId hoặc companyId");
        }
        return invitations.invitability(request);
    }

    private void verify(String provided) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
    }
}
