package com.rikkei.jobs.company.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** HR tạo hoặc sửa chi nhánh công ty. Cố ý không có id, companyId, status: companyId lấy từ JWT qua company_hr, còn status đổi qua endpoint riêng. */
@Data
public class BranchRequest {

    @NotBlank(message = "Tên chi nhánh không được để trống")
    @Size(max = 255, message = "Tên chi nhánh tối đa 255 ký tự")
    private String name;

    /** Mã tỉnh/thành trong danh mục chuẩn (phân biệt hoa thường); backend tự gán city bằng tên tỉnh. */
    @NotBlank(message = "Vui lòng chọn tỉnh/thành")
    @Size(max = 50, message = "Mã tỉnh/thành tối đa 50 ký tự")
    private String provinceCode;

    @NotBlank(message = "Địa chỉ không được để trống")
    @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự")
    private String address;
}
