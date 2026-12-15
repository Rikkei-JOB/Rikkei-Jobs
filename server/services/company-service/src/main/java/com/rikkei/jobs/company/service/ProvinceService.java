package com.rikkei.jobs.company.service;

import com.rikkei.jobs.company.dto.response.ProvinceResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Danh mục 34 tỉnh/thành, nguồn duy nhất của hệ thống. */
public interface ProvinceService {

    /** Toàn bộ danh mục theo thứ tự cố định trong file. */
    List<ProvinceResponse> list();

    /** Mã có tồn tại trong danh mục không (phân biệt hoa thường; null trả false). */
    boolean exists(String code);

    /** Tên hiển thị của mã tỉnh; mã lạ hoặc null trả rỗng. */
    Optional<String> nameOf(String code);

    /** Các tỉnh có mã trong codes, theo thứ tự danh mục; bỏ mã lạ và mã trùng. */
    List<ProvinceResponse> resolve(Collection<String> codes);
}
