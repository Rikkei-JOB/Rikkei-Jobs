package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.company.entity.*;
import com.rikkei.jobs.company.repository.*;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

/** Protected by InternalKeyFilter; never exposed by the gateway. */
@RestController
@RequestMapping("/internal/jobs")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InternalInternshipJobController {
    private final JobRepository jobs;
    private final CompanyRepository companies;
    public record Context(UUID jobId, UUID companyId, String companyName, String title,
                          String type, String status, String preferredBatch, Integer durationWeeks) {}
    public record ContextPage(List<Context> items, long total, int page, int size) {}

    @GetMapping("/{jobId}/internship-context")
    public Context one(@PathVariable UUID jobId) {
        return contexts(List.of(jobs.findById(jobId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD")))) .getFirst();
    }

    @GetMapping("/internship-demands")
    public ContextPage demands(@RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "20") int size) {
        if (page < 1 || size < 1 || size > 100) throw new BadRequestException("Phân trang không hợp lệ");
        var result = jobs.findAll((root, query, cb) -> cb.and(
            cb.equal(root.get("type"), JobType.INTERNSHIP),
            cb.equal(root.get("status"), JobStatus.APPROVED)),
            PageRequest.of(page - 1, size, Sort.by("title", "id")));
        return new ContextPage(contexts(result.getContent()), result.getTotalElements(), page, size);
    }

    @PostMapping("/internship-contexts")
    public List<Context> lookup(@RequestBody List<UUID> ids) {
        if (ids == null || ids.size() > 100 || ids.contains(null))
            throw new BadRequestException("Tối đa 100 mã JD hợp lệ");
        return contexts(jobs.findAllById(ids));
    }

    private List<Context> contexts(List<Job> list) {
        Map<UUID, String> names = new HashMap<>();
        companies.findAllById(list.stream().map(Job::getCompanyId).distinct().toList())
            .forEach(c -> names.put(c.getId(), c.getName()));
        return list.stream().map(j -> new Context(j.getId(), j.getCompanyId(), names.get(j.getCompanyId()),
            j.getTitle(), j.getType() == null ? null : j.getType().name(), j.getStatus().name(),
            j.getPreferredBatch(), j.getDurationWeeks())).toList();
    }
}
