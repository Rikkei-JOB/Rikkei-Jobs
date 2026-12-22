package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.UpskillingExportFile;

/** DT-04: xuất Excel danh sách đào tạo bổ sung theo cùng bộ lọc với bảng. */
public interface UpskillingExportService {

    UpskillingExportFile export(String courseName, String classCode, String status, String skillId);
}
