package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.company.dto.response.CandidateCardResponse;
import com.rikkei.jobs.company.dto.response.MatchResponse.SkillMatchResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * NT-08: tạo file .xlsx từ đúng các thẻ ứng viên mà màn tìm kiếm trả cho HR.
 *
 * <p>Chỉ dùng các trường của {@link CandidateCardResponse}, vốn không có email, số điện thoại, ngày sinh hay địa chỉ
 * (UT-03), nên file xuất không thể lộ liên hệ dù HR đã được mở liên hệ hay chưa. Mọi ô chữ ghi dạng chuỗi: chuỗi bắt
 * đầu bằng "=", "+", "-", "@" không thành công thức khi mở bằng Excel.
 */
@Component
public class CandidateExcelExporter {

    static final List<String> HEADERS = List.of("STT", "Họ tên", "Giới thiệu", "Chương trình", "Lớp",
        "Điểm khớp", "Dưới mức tối thiểu", "Kỹ năng đạt", "Kỹ năng thiếu", "Quan tâm", "Đã mời", "Đã ứng tuyển");

    public byte[] export(String jobTitle, List<CandidateCardResponse> candidates) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Ung vien");
            CellStyle bold = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            bold.setFont(font);

            int r = 0;
            if (jobTitle != null) {
                Row title = sheet.createRow(r++);
                text(title, 0, "JD: " + jobTitle).setCellStyle(bold);
            }
            Row header = sheet.createRow(r++);
            for (int c = 0; c < HEADERS.size(); c++) {
                text(header, c, HEADERS.get(c)).setCellStyle(bold);
            }
            int index = 1;
            for (CandidateCardResponse card : candidates) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(index++);
                text(row, 1, card.fullName());
                text(row, 2, card.headline());
                text(row, 3, card.program());
                text(row, 4, card.className());
                row.createCell(5).setCellValue(card.matchScore());
                text(row, 6, yesNo(card.belowMinimum()));
                text(row, 7, skills(card.met()));
                text(row, 8, skills(card.missing()));
                text(row, 9, yesNo(card.shortlisted()));
                text(row, 10, yesNo(card.invited()));
                text(row, 11, yesNo(card.applied()));
            }
            int[] widths = {6, 28, 36, 18, 14, 10, 10, 40, 40, 10, 10, 12};
            for (int c = 0; c < widths.length; c++) {
                sheet.setColumnWidth(c, widths[c] * 256);
            }
            sheet.createFreezePane(0, r - candidates.size());
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Không tạo được file Excel", e);
        }
    }

    private static Cell text(Row row, int column, String value) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value == null ? "" : value);
        return cell;
    }

    private static String yesNo(boolean value) {
        return value ? "Có" : "Không";
    }

    private static String skills(List<SkillMatchResponse> skills) {
        if (skills == null || skills.isEmpty()) {
            return "";
        }
        return skills.stream().map(SkillMatchResponse::skill).collect(Collectors.joining(", "));
    }
}
