package com.rikkei.jobs.learning.util;

import com.rikkei.jobs.learning.dto.response.MissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingEnrollmentResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * DT-04: tạo file .xlsx từ danh sách đào tạo bổ sung, mỗi ứng viên một dòng theo đúng thứ tự đầu vào.
 *
 * <p>Mọi ô chữ ghi bằng {@code setCellValue(String)} và không thêm tiền tố, nên chuỗi bắt đầu bằng "=", "+", "-", "@"
 * vẫn là ô chuỗi, không thành công thức khi mở bằng Excel. Dùng {@link SXSSFWorkbook} để không giữ cả file trong bộ nhớ.
 */
@Component
public class UpskillingExcelExporter {

    static final List<String> HEADERS = List.of("Họ tên", "Lớp", "Khoá", "Mục tiêu", "Readiness",
        "Kỹ năng thiếu", "Khoá học");

    private static final int[] WIDTHS = {28, 14, 14, 26, 12, 50, 60};
    private static final int WINDOW_SIZE = 100;

    public byte[] export(List<UpskillingRowResponse> rows) {
        SXSSFWorkbook workbook = new SXSSFWorkbook(WINDOW_SIZE);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            SXSSFSheet sheet = workbook.createSheet("Dao tao bo sung");
            CellStyle bold = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            bold.setFont(font);

            Row header = sheet.createRow(0);
            for (int c = 0; c < HEADERS.size(); c++) {
                text(header, c, HEADERS.get(c)).setCellStyle(bold);
            }
            int r = 1;
            for (UpskillingRowResponse item : rows) {
                Row row = sheet.createRow(r++);
                text(row, 0, item.candidate() == null ? null : item.candidate().fullName());
                text(row, 1, item.classCode());
                text(row, 2, item.courseName());
                text(row, 3, targetName(item.target()));
                if (item.readiness() == null) {
                    text(row, 4, "Chưa có phân tích");
                } else {
                    row.createCell(4).setCellValue(item.readiness().doubleValue());
                }
                text(row, 5, missingSkills(item.missingSkills()));
                text(row, 6, enrollments(item.enrollments()));
            }
            for (int c = 0; c < WIDTHS.length; c++) {
                sheet.setColumnWidth(c, WIDTHS[c] * 256);
            }
            sheet.createFreezePane(0, 1);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Không tạo được file Excel", e);
        } finally {
            workbook.dispose();
            try {
                workbook.close();
            } catch (IOException ignored) {
                // đã dọn file tạm bằng dispose(); lỗi đóng không ảnh hưởng kết quả
            }
        }
    }

    private static Cell text(Row row, int column, String value) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value == null ? "" : value);
        return cell;
    }

    private static String targetName(TargetResponse target) {
        if (target == null) {
            return "Chưa đặt mục tiêu";
        }
        if (target.name() != null && !target.name().isBlank()) {
            return target.name();
        }
        return "Theo tin tuyển dụng";
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String missingSkills(List<MissingSkillResponse> skills) {
        if (skills == null || skills.isEmpty()) {
            return "";
        }
        return skills.stream().map(s -> s.name() + " (" + plain(s.gap()) + ")").collect(Collectors.joining("; "));
    }

    private static String enrollments(List<UpskillingEnrollmentResponse> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        return items.stream().map(e -> e.course().name() + " (" + e.status().name() + ", " + e.progress() + "%, "
            + (e.score() == null ? "chưa có điểm" : plain(e.score())) + ")").collect(Collectors.joining("; "));
    }
}
