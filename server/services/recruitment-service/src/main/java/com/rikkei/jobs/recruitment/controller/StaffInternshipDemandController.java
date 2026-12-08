package com.rikkei.jobs.recruitment.controller;
import com.rikkei.jobs.recruitment.client.InternshipPmClient;
import com.rikkei.jobs.recruitment.service.InternshipPlacementQueryService;
import com.rikkei.jobs.recruitment.entity.InternshipPlacement;
import com.rikkei.jobs.common.dto.response.PageResponse;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/staff") @RequiredArgsConstructor @PreAuthorize("hasRole('STAFF')")
public class StaffInternshipDemandController {
    private final InternshipPlacementQueryService queries;
    private final InternshipPmClient pm;
    @GetMapping("/internship-demands")
    public PageResponse<Map<String,Object>> demands(@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return queries.demands(page,size);
    }
    @GetMapping("/internship-demands/{jobId}/candidates")
    public PageResponse<InternshipPlacementQueryService.Candidate> candidates(@PathVariable UUID jobId,
        @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {return queries.candidates(jobId,page,size);}
    @GetMapping("/internship-batches")
    public List<InternshipPmClient.BatchOption> batches(){return pm.batches();}
    @GetMapping("/internship-placements")
    public PageResponse<InternshipPlacement> history(@RequestParam(required=false) String status,
        @RequestParam(required=false) UUID jobId,@RequestParam(required=false) UUID userId,
        @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return queries.history(status,jobId,userId,page,size);
    }
}
