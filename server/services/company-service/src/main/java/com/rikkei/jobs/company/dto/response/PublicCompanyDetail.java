package com.rikkei.jobs.company.dto.response;

import java.util.List;
import java.util.UUID;

/** GET /public/companies/{id}: hồ sơ công khai (gồm ảnh giới thiệu theo thứ tự hiển thị), không có mã số thuế, trạng thái hay tài khoản HR. */
public record PublicCompanyDetail(UUID id, String name, String logoUrl, String industry, String size, String city,
                                  String address, String website, String description, long openJobs,
                                  List<String> images) {
}
