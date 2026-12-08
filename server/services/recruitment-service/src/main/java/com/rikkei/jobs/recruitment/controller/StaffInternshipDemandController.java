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
    public PageResponse<Map<String,Object>> demands(@RequestParam(name="page",defaultValue="1") int page,@RequestParam(name="size",defaultValue="20") int size,@RequestParam(name="q",required=false) String q) {
        return queries.demands(page,size,q);
    }
    @GetMapping("/internship-demands/{jobId}/candidates")
    public PageResponse<InternshipPlacementQueryService.Candidate> candidates(@PathVariable("jobId") UUID jobId,
        @RequestParam(name="page",defaultValue="1") int page,@RequestParam(name="size",defaultValue="20") int size) {return queries.candidates(jobId,page,size);}
    @GetMapping("/internship-batches")
    public List<InternshipPmClient.BatchOption> batches(){return pm.batches();}
    @GetMapping("/internship-placements")
    public PageResponse<com.rikkei.jobs.recruitment.dto.InternshipPlacementHistoryItem> history(@RequestParam(name="status",required=false) String status,
        @RequestParam(name="jobId",required=false) UUID jobId,@RequestParam(name="userId",required=false) UUID userId,
        @RequestParam(name="page",defaultValue="1") int page,@RequestParam(name="size",defaultValue="20") int size) {
        return queries.history(status,jobId,userId,page,size);
    }
}
