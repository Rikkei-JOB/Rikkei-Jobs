package com.rikkei.jobs.learning.dto.response;

/** DT-04: file Excel xuất danh sách đào tạo bổ sung (nội dung, tên file, số ứng viên). */
public record UpskillingExportFile(byte[] content, String fileName, int rows) {
}
