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

    @NotBlank(message = "Thành phố không được để trống")
    @Size(max = 100, message = "Thành phố tối đa 100 ký tự")
    private String city;

    @NotBlank(message = "Địa chỉ không được để trống")
    @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự")
    private String address;
}
