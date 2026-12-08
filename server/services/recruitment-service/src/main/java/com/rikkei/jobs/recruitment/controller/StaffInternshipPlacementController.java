package com.rikkei.jobs.recruitment.controller;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.recruitment.entity.InternshipPlacement;
import com.rikkei.jobs.recruitment.service.InternshipPlacementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/staff/internship-placements")
@RequiredArgsConstructor @PreAuthorize("hasRole('STAFF')")
public class StaffInternshipPlacementController {
    private final InternshipPlacementService service;
    public record Place(@NotNull UUID jobId,@NotNull UUID userId,@NotBlank @Size(max=100) String batchId) {}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public InternshipPlacement place(@AuthenticationPrincipal AuthPrincipal actor,@Valid @RequestBody Place input) {
        return service.place(actor.getUserId(),input.jobId(),input.userId(),input.batchId());
    }
    @PostMapping("/{id}/cancel")
    public InternshipPlacement cancel(@AuthenticationPrincipal AuthPrincipal actor,@PathVariable("id") UUID id) {
        return service.cancel(actor.getUserId(),id);
    }
}
