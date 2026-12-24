package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.recruitment.dto.request.DeclineInvitationRequest;
import com.rikkei.jobs.recruitment.dto.request.UpdateInvitationPrefsRequest;
import com.rikkei.jobs.recruitment.dto.response.InvitationFeedResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationPrefsResponse;
import com.rikkei.jobs.recruitment.service.InvitationService;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * DN-03: ứng viên xem lời mời và tự đặt mức "không" của mình.
 *
 * <p>Bốn mức nói không: từng lời mời (decline), từng công ty (blockCompany), tạm nghỉ (pausedUntil),
 * theo cấp độ (levels). Cộng một mức mặc định không cần làm gì — trần lời mời đang chờ, kiểm ở InvitationGate.
 */
@RestController
@RequestMapping("/recruitment/me")
@RequiredArgsConstructor
@PreAuthorize(Roles.CANDIDATE)
public class CandidateInvitationController {

    private final InvitationService invitations;

    @GetMapping("/invitations")
    @Operation(summary = "Ứng viên xem lời mời ứng tuyển của mình",
        description = "CANDIDATE. page từ 1, size 1–100. expired suy từ hạn nộp theo giờ Việt Nam.")
    public InvitationFeedResponse list(@AuthenticationPrincipal AuthPrincipal actor,
        @RequestParam(required = false) String status,
        @RequestParam(defaultValue = "1") int page,
        @RequestParam(defaultValue = "10") int size) {
        return invitations.listMine(actor.getUserId(), status, page, size);
    }

    @PostMapping("/invitations/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Từ chối một lời mời",
        description = "CANDIDATE. Không cần nêu lý do. blockCompany=true thì không nhận lời mời của công ty đó nữa. 404 nếu lời mời của người khác, 409 nếu đã trả lời.")
    public void decline(@AuthenticationPrincipal AuthPrincipal actor, @PathVariable UUID id,
        @RequestBody(required = false) DeclineInvitationRequest request) {
        invitations.decline(actor.getUserId(), id, request != null && request.blockCompany());
    }

    @GetMapping("/invitation-prefs")
    @Operation(summary = "Xem tuỳ chọn nhận lời mời", description = "CANDIDATE.")
    public InvitationPrefsResponse prefs(@AuthenticationPrincipal AuthPrincipal actor) {
        return invitations.prefs(actor.getUserId());
    }

    @PutMapping("/invitation-prefs")
    @Operation(summary = "Đặt tuỳ chọn nhận lời mời",
        description = "CANDIDATE. Thay toàn bộ danh sách cấp độ. Tạm nghỉ tối đa 90 ngày; quá thì 400.")
    public InvitationPrefsResponse updatePrefs(@AuthenticationPrincipal AuthPrincipal actor,
        @RequestBody UpdateInvitationPrefsRequest request) {
        return invitations.updatePrefs(actor.getUserId(), request);
    }

    @DeleteMapping("/invitation-blocks/{companyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Bỏ chặn một công ty", description = "CANDIDATE, idempotent.")
    public void unblock(@AuthenticationPrincipal AuthPrincipal actor, @PathVariable UUID companyId) {
        invitations.unblock(actor.getUserId(), companyId);
    }
}
