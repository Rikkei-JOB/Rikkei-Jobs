package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.company.dto.response.CloudinarySignResponse;
import com.rikkei.jobs.company.service.CloudinarySignatureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: {@code POST /api/v1/companies/images/sign} (DN-01/DN-02). */
@Tag(name = "HR - Ảnh giới thiệu")
@RestController
@RequestMapping("/companies/images")
@RequiredArgsConstructor
public class CompanyImageController {

    private final CloudinarySignatureService signatureService;

    @Operation(
            summary = "Ký upload ảnh giới thiệu",
            description = "Vai trò: HR. Dùng chung cho ảnh giới thiệu công ty (DN-01) và ảnh JD (DN-02). "
                    + "Trình duyệt POST thẳng tệp ảnh lên Cloudinary kèm các trường trả về; "
                    + "response không bao giờ chứa API secret.")
    @ApiResponse(responseCode = "200", description = "Thông tin chữ ký upload lên Cloudinary (không chứa API secret)")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token; ACCOUNT_DISABLED: HR hoặc công ty đang bị khoá")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải HR; COMPANY_LOCKED: công ty đang bị khoá")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: HR chưa gắn công ty")
    @ApiResponse(responseCode = "503", description = "IMAGE_UPLOAD_NOT_CONFIGURED: chưa cấu hình dịch vụ lưu ảnh")
    @PostMapping("/sign")
    @PreAuthorize(Roles.HR)
    public CloudinarySignResponse sign(@AuthenticationPrincipal AuthPrincipal principal) {
        return signatureService.signUpload(principal.getUserId());
    }
}
