package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingExportFile;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingSummaryResponse;
import com.rikkei.jobs.learning.service.StaffLearningPathService;
import com.rikkei.jobs.learning.service.UpskillingExportService;
import com.rikkei.jobs.learning.service.UpskillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: /api/v1/staff/upskilling (DT-04). */
@Tag(name = "Theo dõi đào tạo bổ sung")
@RestController
@RequiredArgsConstructor
public class UpskillingController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final UpskillingService upskillingService;
    private final UpskillingExportService exportService;
    private final StaffLearningPathService staffLearningPathService;

    @Operation(
            summary = "Danh sách ứng viên theo dõi đào tạo bổ sung",
            description = "Vai trò: STAFF. Bộ lọc: courseName = tên khoá học, so khớp đúng toàn bộ tên và không phân biệt hoa thường; "
                    + "classCode = mã lớp, cũng so khớp đúng và không phân biệt hoa thường; status = ứng viên có ít nhất một ghi danh ở trạng thái đó; "
                    + "skillId = ứng viên đang thiếu kỹ năng đó. Phân trang page từ 1, size tối đa 100.")
    @ApiResponse(responseCode = "200", description = "Một trang ứng viên (có thể rỗng)")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR / BAD_REQUEST: bộ lọc hoặc phân trang không hợp lệ")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải nhân viên")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được hệ thống ngoài")
    @GetMapping("/staff/upskilling")
    @PreAuthorize(Roles.STAFF)
    public PageResponse<UpskillingRowResponse> list(
            @RequestParam(name = "courseName", required = false) String courseName,
            @RequestParam(name = "classCode", required = false) String classCode,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "skillId", required = false) String skillId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return upskillingService.list(courseName, classCode, status, skillId, page, size);
    }

    @Operation(
            summary = "Tổng hợp đào tạo bổ sung",
            description = "Vai trò: STAFF. Số đang học, số đã hoàn thành và tối đa 5 kỹ năng bị thiếu nhiều nhất.")
    @ApiResponse(responseCode = "200", description = "Phần tổng hợp")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: yêu cầu không hợp lệ")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải nhân viên")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được hệ thống ngoài")
    @GetMapping("/staff/upskilling/summary")
    @PreAuthorize(Roles.STAFF)
    public UpskillingSummaryResponse summary() {
        return upskillingService.summary();
    }

    @Operation(
            summary = "Xuất danh sách đào tạo bổ sung ra Excel",
            description = "Vai trò: STAFF. Cùng bộ lọc courseName, classCode, status, skillId và cùng thứ tự với "
                    + "GET /staff/upskilling, không phân trang. Tối đa 5000 ứng viên, vượt thì 400. "
                    + "Cột: Họ tên, Lớp, Khoá, Mục tiêu, Readiness, Kỹ năng thiếu, Khoá học. "
                    + "Header X-Export-Rows: số ứng viên.")
    @ApiResponse(responseCode = "200", description = "File .xlsx")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: bộ lọc không hợp lệ hoặc vượt 5000 ứng viên")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải nhân viên")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được hệ thống ngoài")
    @GetMapping(value = "/staff/upskilling/export", produces = XLSX)
    @PreAuthorize(Roles.STAFF)
    public ResponseEntity<byte[]> export(
            @RequestParam(name = "courseName", required = false) String courseName,
            @RequestParam(name = "classCode", required = false) String classCode,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "skillId", required = false) String skillId) {
        UpskillingExportFile file = exportService.export(courseName, classCode, status, skillId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(XLSX))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Export-Rows", String.valueOf(file.rows()))
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition, X-Export-Rows")
                .body(file.content());
    }

    @Operation(
            summary = "Xem lộ trình học của một ứng viên",
            description = "Vai trò: STAFF. Chỉ đọc lộ trình ACTIVE đã lưu, không đồng bộ ghi danh và không gọi hệ thống ngoài. "
                    + "uncovered luôn rỗng; radar và synced luôn null. readiness.current lấy từ ảnh chụp phân tích gần nhất, "
                    + "null nếu chưa có hoặc mục tiêu hiện hành đã khác lộ trình.")
    @ApiResponse(responseCode = "200", description = "Lộ trình hiện hành của ứng viên")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: userId không phải UUID")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải nhân viên")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: ứng viên chưa có lộ trình hiện hành")
    @GetMapping("/staff/upskilling/{userId}/learning-path")
    @PreAuthorize(Roles.STAFF)
    public LearningPathResponse learningPath(@PathVariable(name = "userId") UUID userId) {
        return staffLearningPathService.get(userId);
    }
}
