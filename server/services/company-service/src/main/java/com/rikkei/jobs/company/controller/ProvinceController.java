package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.company.dto.response.ProvinceResponse;
import com.rikkei.jobs.company.service.ProvinceService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Danh mục tỉnh/thành. Không dùng @PreAuthorize: mọi vai trò đã đăng nhập đều được đọc, và không cần biết người gọi là ai. */
@RestController
@RequestMapping("/companies/provinces")
@RequiredArgsConstructor
public class ProvinceController {

    private final ProvinceService provinceService;

    @GetMapping
    public List<ProvinceResponse> list() {
        return provinceService.list();
    }
}
