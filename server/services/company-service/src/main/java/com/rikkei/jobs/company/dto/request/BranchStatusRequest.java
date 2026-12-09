package com.rikkei.jobs.company.dto.request;

import com.rikkei.jobs.company.entity.BranchStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** HR đổi trạng thái hoạt động của chi nhánh (ACTIVE hoặc INACTIVE). */
@Data
public class BranchStatusRequest {

    @NotNull(message = "Trạng thái không được để trống")
    private BranchStatus status;
}
