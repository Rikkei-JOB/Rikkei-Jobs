package com.rikkei.jobs.company.service;

import com.rikkei.jobs.company.dto.request.BranchRequest;
import com.rikkei.jobs.company.dto.response.BranchResponse;
import com.rikkei.jobs.company.entity.BranchStatus;
import java.util.List;
import java.util.UUID;

/** Nghiệp vụ quản lý chi nhánh của đúng công ty mà HR thuộc về (xác định qua bảng company_hr). */
public interface BranchService {

    /**
     * Danh sách chi nhánh của công ty HR. {@code status == null} trả cả hai trạng thái (ACTIVE xếp trước, rồi theo tên);
     * có {@code status} thì chỉ trả trạng thái đó. Đọc được kể cả khi công ty LOCKED.
     */
    List<BranchResponse> list(UUID hrUserId, BranchStatus status);

    /** Tạo chi nhánh mới ở trạng thái ACTIVE; công ty LOCKED thì COMPANY_LOCKED, trùng tên trong công ty thì ConflictException. */
    BranchResponse create(UUID hrUserId, BranchRequest request);

    /** Sửa thông tin chi nhánh của công ty mình; chi nhánh công ty khác hoặc không tồn tại đều ném ResourceNotFoundException. */
    BranchResponse update(UUID hrUserId, UUID branchId, BranchRequest request);

    /** Đổi trạng thái hoạt động của chi nhánh; trùng trạng thái hiện tại thì giữ nguyên không ghi lại. */
    BranchResponse changeStatus(UUID hrUserId, UUID branchId, BranchStatus status);
}
