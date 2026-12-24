package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.company.dto.response.CandidateSearchResponse;
import com.rikkei.jobs.company.service.CandidateSourcingService;
import com.rikkei.jobs.company.service.ShortlistService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** DN-03: danh sách ứng viên HR quan tâm cho một JD. Dùng chung trong công ty, không riêng từng HR. */
@Tag(name = "HR - Tìm ứng viên")
@RestController
@RequestMapping("/jobs/{jobId}/shortlist")
@RequiredArgsConstructor
public class JobShortlistController {

    private final ShortlistService shortlists;
    private final CandidateSourcingService sourcing;

    @PostMapping("/{candidateId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Thêm ứng viên vào danh sách quan tâm",
        description = "Vai trò: HR. 404 nếu JD không thuộc công ty mình hoặc không tồn tại; 409 nếu đã có; 403 nếu công ty bị khoá.")
    public Map<String, Boolean> add(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId, @PathVariable UUID candidateId) {
        shortlists.add(actor.getUserId(), jobId, candidateId);
        return Map.of("shortlisted", true);
    }

    @DeleteMapping("/{candidateId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Bỏ ứng viên khỏi danh sách quan tâm",
        description = "Vai trò: HR, idempotent. 404 nếu JD không thuộc công ty mình; 403 nếu công ty bị khoá.")
    public void remove(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId, @PathVariable UUID candidateId) {
        shortlists.remove(actor.getUserId(), jobId, candidateId);
    }

    @GetMapping
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Xem danh sách quan tâm của JD",
        description = "Vai trò: HR. Trả cùng hình dạng thẻ ứng viên như màn tìm kiếm, kèm điểm khớp. "
            + "page từ 1, size 1–100. Công ty bị khoá vẫn xem được.")
    public CandidateSearchResponse list(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId,
        @RequestParam(name = "page", defaultValue = "1") int page,
        @RequestParam(name = "size", defaultValue = "20") int size,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return sourcing.shortlist(actor.getUserId(), jobId, page, size, authorization);
    }
}
