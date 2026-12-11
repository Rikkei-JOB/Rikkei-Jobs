package com.rikkei.jobs.assessment.dto.admin;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Quản trị mẫu phiếu đánh giá (NT-12), chỉ ADMIN: /admin/evaluation-templates. */
public final class AdminTemplateDtos {
    private AdminTemplateDtos() { }

    public record AdminCriterionView(UUID id, String skillCode, String description, BigDecimal weight, int sortOrder) { }

    /** inUse: đã có phiếu hoặc bản tự đánh giá dùng mẫu này, nên không đổi được tiêu chí và bối cảnh; xoá thì chỉ tắt. */
    public record AdminTemplateView(UUID id, String name, String position, String targetPositionCode,
                                    EvaluationContext context, boolean active, boolean inUse,
                                    List<AdminCriterionView> criteria) { }

    public record CriterionRequest(
            @NotBlank(message = "Chọn kỹ năng cho tiêu chí")
            @Pattern(regexp = "[A-Za-z0-9_]{1,100}", message = "Mã kỹ năng không hợp lệ") String skillCode,
            @NotBlank(message = "Nhập mô tả tiêu chí")
            @Size(max = 500, message = "Mô tả tối đa 500 ký tự") String description,
            @NotNull(message = "Nhập trọng số")
            @DecimalMin(value = "0", inclusive = false, message = "Trọng số phải lớn hơn 0")
            @DecimalMax(value = "100", message = "Trọng số tối đa 100") BigDecimal weight) { }

    public record TemplateRequest(
            @NotBlank(message = "Nhập tên mẫu phiếu") @Size(max = 255, message = "Tên tối đa 255 ký tự") String name,
            @Size(max = 255, message = "Vị trí tối đa 255 ký tự") String position,
            @Pattern(regexp = "[A-Za-z0-9_]{0,100}", message = "Mã vị trí không hợp lệ") String targetPositionCode,
            @NotNull(message = "Chọn bối cảnh đánh giá") EvaluationContext context,
            Boolean active,
            @NotEmpty(message = "Mẫu phiếu cần ít nhất 1 tiêu chí")
            @Size(max = 50, message = "Tối đa 50 tiêu chí") List<@Valid CriterionRequest> criteria,
            @Size(max = 500, message = "Lý do tối đa 500 ký tự") String reason) { }

    public record DeleteTemplateResult(UUID id, boolean deleted, boolean deactivated, String message) { }
}
