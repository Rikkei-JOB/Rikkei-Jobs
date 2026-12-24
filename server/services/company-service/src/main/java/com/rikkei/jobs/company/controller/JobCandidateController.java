package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.company.dto.request.InviteCandidateRequest;
import com.rikkei.jobs.company.dto.response.CandidateSearchResponse;
import com.rikkei.jobs.company.dto.response.InviteCreatedResponse;
import com.rikkei.jobs.company.service.CandidateSourcingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** DN-03: tìm ứng viên công khai hợp với một JD. Chỉ hồ sơ đã công khai theo HS-05 mới xuất hiện. */
@Tag(name = "HR - Tìm ứng viên")
@RestController
@RequestMapping("/jobs/{jobId}")
@RequiredArgsConstructor
public class JobCandidateController {

    private final CandidateSourcingService sourcing;

    @GetMapping("/candidates")
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Tìm ứng viên phù hợp với JD",
        description = "Vai trò: HR. Sắp theo điểm khớp giảm dần, cùng điểm thì theo tên. minScore 0–100; skillIds: đạt mọi "
            + "kỹ năng đã chọn (kỹ năng JD yêu cầu: điểm ≥ điểm tối thiểu của JD; kỹ năng khác: có điểm xác thực); q: tìm theo tên hoặc headline (không phân biệt hoa thường và dấu, "
            + "tối đa 100 ký tự). Bắt buộc phân trang: page từ 1, size 1–50. NT-16: đọc từ bộ đệm điểm khớp "
            + "match_scores, chỉ tính lại dòng stale (JD đổi kỹ năng hoặc điểm kỹ năng ứng viên đổi); truncated luôn "
            + "false. noSkills=true khi JD chưa có kỹ năng. Header X-Response-Time: thời gian xử lý ở service. "
            + "Không bao giờ trả email hay số điện thoại của ứng viên.")
    public CandidateSearchResponse search(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId,
        @RequestParam(name = "minScore", required = false) Integer minScore,
        @RequestParam(name = "skillIds", required = false) List<UUID> skillIds,
        @RequestParam(name = "q", required = false) String q,
        @RequestParam(name = "page", defaultValue = "1") int page,
        @RequestParam(name = "size", defaultValue = "20") int size,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return sourcing.search(actor.getUserId(), jobId, minScore, skillIds, q, page, size, authorization);
    }

    @GetMapping(value = "/candidates/export",
        produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Xuất danh sách ứng viên ra Excel (NT-08)",
        description = "Vai trò: HR. Cùng bộ lọc minScore, skillIds, q và thứ tự với GET /jobs/{jobId}/candidates; "
            + "tối đa 1.000 dòng đầu. Cột: STT, họ tên, giới thiệu, chương trình, lớp, điểm khớp, dưới mức tối thiểu, "
            + "kỹ năng đạt/thiếu, quan tâm, đã mời, đã ứng tuyển. Không bao giờ có email hay số điện thoại. "
            + "Header X-Export-Rows: số dòng; X-Export-Truncated: true khi còn ứng viên sau dòng cuối. "
            + "404 khi JD không thuộc công ty mình.")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId,
        @RequestParam(name = "minScore", required = false) Integer minScore,
        @RequestParam(name = "skillIds", required = false) List<UUID> skillIds,
        @RequestParam(name = "q", required = false) String q,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        CandidateSourcingService.CandidateExport file =
            sourcing.exportCandidates(actor.getUserId(), jobId, minScore, skillIds, q, authorization);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(file.fileName()).build().toString())
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
            .header("X-Export-Rows", String.valueOf(file.rows()))
            .header("X-Export-Truncated", String.valueOf(file.truncated()))
            .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                "Content-Disposition, X-Export-Rows, X-Export-Truncated")
            .body(file.content());
    }

    @PostMapping("/invite/{candidateId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Mời ứng viên ứng tuyển",
        description = "Vai trò: HR. Lời nhắn 50–500 ký tự và bắt buộc. 409 INVITE_LOW_MATCH khi điểm khớp thấp, "
            + "INVITE_QUOTA_FULL khi JD hết hạn mức, INVITE_JOB_NOT_OPEN khi JD chưa duyệt hoặc hết hạn, "
            + "INVITE_ALREADY_APPLIED khi ứng viên đã nộp đơn, INVITE_NOT_ACCEPTING cho mọi lý do thuộc về "
            + "ứng viên (không phân biệt được lý do nào). 404 khi JD không thuộc công ty mình hoặc ứng viên "
            + "không còn công khai hồ sơ.")
    public InviteCreatedResponse invite(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId, @PathVariable UUID candidateId,
        @RequestBody InviteCandidateRequest request,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return sourcing.invite(actor.getUserId(), jobId, candidateId,
            request == null ? null : request.message(), authorization);
    }
}
