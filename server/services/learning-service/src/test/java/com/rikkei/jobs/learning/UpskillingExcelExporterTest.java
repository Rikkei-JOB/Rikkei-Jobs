package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.response.CandidateRefResponse;
import com.rikkei.jobs.learning.dto.response.CourseRefResponse;
import com.rikkei.jobs.learning.dto.response.MissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingEnrollmentResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.util.UpskillingExcelExporter;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** DT-04: kiểm thử file Excel xuất danh sách đào tạo bổ sung. */
class UpskillingExcelExporterTest {

    private final UpskillingExcelExporter exporter = new UpskillingExcelExporter();

    private static UpskillingRowResponse row(String name, TargetResponse target, Integer readiness,
            List<MissingSkillResponse> missing, List<UpskillingEnrollmentResponse> enrollments) {
        return new UpskillingRowResponse(new CandidateRefResponse(UUID.randomUUID(), name), "K1", "Khoá 1",
                target, missing, enrollments, readiness);
    }

    private static UpskillingRowResponse simple(String name) {
        return row(name, null, null, List.of(), List.of());
    }

    private Sheet read(byte[] bytes, XSSFWorkbook[] holder) throws Exception {
        holder[0] = new XSSFWorkbook(new ByteArrayInputStream(bytes));
        return holder[0].getSheetAt(0);
    }

    @Test
    void writesHeaderRowInOrder() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            Sheet sheet = read(exporter.export(List.of(simple("A"))), wb);
            assertThat(sheet.getSheetName()).isEqualTo("Dao tao bo sung");
            List<String> headers = new ArrayList<>();
            for (Cell c : sheet.getRow(0)) {
                headers.add(c.getStringCellValue());
            }
            assertThat(headers).containsExactly("Họ tên", "Lớp", "Khoá", "Mục tiêu", "Readiness",
                    "Kỹ năng thiếu", "Khoá học");
        } finally {
            wb[0].close();
        }
    }

    @Test
    void writesOneRowPerCandidateInInputOrder() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            Sheet sheet = read(exporter.export(List.of(simple("Zed"), simple("An"), simple("Bình"))), wb);
            assertThat(sheet.getLastRowNum()).isEqualTo(3);
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Zed");
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("An");
            assertThat(sheet.getRow(3).getCell(0).getStringCellValue()).isEqualTo("Bình");
            assertThat(sheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("K1");
            assertThat(sheet.getRow(1).getCell(2).getStringCellValue()).isEqualTo("Khoá 1");
        } finally {
            wb[0].close();
        }
    }

    @Test
    void targetVariants() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            Sheet sheet = read(exporter.export(List.of(
                    row("A", null, null, List.of(), List.of()),
                    row("B", new TargetResponse(TargetType.POSITION, UUID.randomUUID(), "Backend Developer"),
                            null, List.of(), List.of()),
                    row("C", new TargetResponse(TargetType.JOB, UUID.randomUUID(), null),
                            null, List.of(), List.of()))), wb);
            assertThat(sheet.getRow(1).getCell(3).getStringCellValue()).isEqualTo("Chưa đặt mục tiêu");
            assertThat(sheet.getRow(2).getCell(3).getStringCellValue()).isEqualTo("Backend Developer");
            assertThat(sheet.getRow(3).getCell(3).getStringCellValue()).isEqualTo("Theo tin tuyển dụng");
        } finally {
            wb[0].close();
        }
    }

    @Test
    void readinessNullIsStringAndNumberIsNumeric() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            Sheet sheet = read(exporter.export(List.of(
                    row("A", null, null, List.of(), List.of()),
                    row("B", null, 72, List.of(), List.of()))), wb);
            Cell none = sheet.getRow(1).getCell(4);
            assertThat(none.getCellType()).isEqualTo(CellType.STRING);
            assertThat(none.getStringCellValue()).isEqualTo("Chưa có phân tích");
            Cell number = sheet.getRow(2).getCell(4);
            assertThat(number.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(number.getNumericCellValue()).isEqualTo(72.0);
        } finally {
            wb[0].close();
        }
    }

    @Test
    void missingSkillsAndCoursesFormatting() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            UpskillingRowResponse withData = row("A", null, 50,
                    List.of(new MissingSkillResponse(UUID.randomUUID(), "Java", new BigDecimal("30.00")),
                            new MissingSkillResponse(UUID.randomUUID(), "SQL", new BigDecimal("12.5"))),
                    List.of(new UpskillingEnrollmentResponse(new CourseRefResponse("c1", "Java Core"), 40,
                                    new BigDecimal("8.50"), EnrollmentStatus.IN_PROGRESS),
                            new UpskillingEnrollmentResponse(new CourseRefResponse("c2", "SQL Basic"), 0, null,
                                    EnrollmentStatus.ENROLLED)));
            Sheet sheet = read(exporter.export(List.of(withData, simple("B"))), wb);
            assertThat(sheet.getRow(1).getCell(5).getStringCellValue()).isEqualTo("Java (30); SQL (12.5)");
            assertThat(sheet.getRow(1).getCell(6).getStringCellValue())
                    .isEqualTo("Java Core (IN_PROGRESS, 40%, 8.5); SQL Basic (ENROLLED, 0%, chưa có điểm)");
            assertThat(sheet.getRow(2).getCell(5).getStringCellValue()).isEmpty();
            assertThat(sheet.getRow(2).getCell(6).getStringCellValue()).isEmpty();
        } finally {
            wb[0].close();
        }
    }

    @Test
    void formulaLikeValuesStayStringCells() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            List<String> names = List.of("=HYPERLINK(\"http://x\",\"a\")", "+1", "-1", "@SUM(A1)");
            List<UpskillingRowResponse> rows = new ArrayList<>();
            for (String n : names) {
                rows.add(simple(n));
            }
            Sheet sheet = read(exporter.export(rows), wb);
            for (int i = 0; i < names.size(); i++) {
                Cell cell = sheet.getRow(i + 1).getCell(0);
                assertThat(cell.getCellType()).isEqualTo(CellType.STRING);
                assertThat(cell.getStringCellValue()).isEqualTo(names.get(i));
            }
        } finally {
            wb[0].close();
        }
    }

    @Test
    void emptyListWritesHeaderOnly() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            Sheet sheet = read(exporter.export(List.of()), wb);
            assertThat(sheet.getLastRowNum()).isZero();
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Họ tên");
        } finally {
            wb[0].close();
        }
    }

    @Test
    void handlesMoreThanWindowRows() throws Exception {
        XSSFWorkbook[] wb = new XSSFWorkbook[1];
        try {
            List<UpskillingRowResponse> rows = new ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                rows.add(simple("Ứng viên " + i));
            }
            Sheet sheet = read(exporter.export(rows), wb);
            assertThat(sheet.getLastRowNum()).isEqualTo(1000);
            for (int i = 0; i < 1000; i++) {
                assertThat(sheet.getRow(i + 1).getCell(0).getStringCellValue()).isEqualTo("Ứng viên " + i);
            }
        } finally {
            wb[0].close();
        }
    }
}
