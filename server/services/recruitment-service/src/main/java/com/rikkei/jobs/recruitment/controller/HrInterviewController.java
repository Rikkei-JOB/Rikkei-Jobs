package com.rikkei.jobs.recruitment.controller;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.dto.request.*;
import com.rikkei.jobs.recruitment.dto.response.*;
import com.rikkei.jobs.recruitment.service.InterviewSchedulingService;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/recruitment") @RequiredArgsConstructor @PreAuthorize(Roles.HR)
public class HrInterviewController {
    private final InterviewSchedulingService service;
    private final com.rikkei.jobs.recruitment.service.InterviewQueryService queries;
    @GetMapping("/companies/me/interviews")
    public com.rikkei.jobs.common.dto.response.PageResponse<InterviewCalendarItemResponse> calendar(@AuthenticationPrincipal AuthPrincipal actor,@RequestParam java.time.OffsetDateTime from,@RequestParam java.time.OffsetDateTime to,@RequestParam(required=false) String interviewerEmail,@RequestParam(required=false) String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){return queries.listCompany(actor,from.toInstant(),to.toInstant(),interviewerEmail,status,page,size);}
    @PostMapping("/rounds/{roundId}/slots") @ResponseStatus(HttpStatus.CREATED)
    public InterviewProposalResponse propose(@AuthenticationPrincipal AuthPrincipal actor,@PathVariable UUID roundId,@RequestBody List<InterviewSlotRequest> slots){return service.propose(actor,roundId,slots);}
    @PutMapping("/rounds/{roundId}/slots")
    public InterviewProposalResponse manage(@AuthenticationPrincipal AuthPrincipal actor,@PathVariable UUID roundId,@jakarta.validation.Valid @RequestBody ManageInterviewSlotsRequest request){return service.manage(actor,roundId,request);}
    @PostMapping("/rounds/{roundId}/reschedule")
    public InterviewProposalResponse reschedule(@AuthenticationPrincipal AuthPrincipal actor,@PathVariable UUID roundId,@RequestBody List<InterviewSlotRequest> slots){return service.reschedule(actor,roundId,slots);}
}
