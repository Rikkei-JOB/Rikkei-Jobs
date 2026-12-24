package com.rikkei.jobs.recruitment.report;

import com.rikkei.jobs.recruitment.report.RecruitmentReportResponse.Counts;
import com.rikkei.jobs.recruitment.report.RecruitmentReportResponse.Step;
import com.rikkei.jobs.recruitment.report.RecruitmentReportResponse.Unit;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class RecruitmentReportWorkbook {
    private static final String[] METRICS = {"Lượt xem", "Ứng tuyển", "Phỏng vấn", "Offer", "Nhận việc"};

    public byte[] write(RecruitmentReportService.Result result, boolean includeViewConversion) {
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var report = result.report();
            var filter = result.filter();
            Sheet overview = book.createSheet("Tổng quan");
            row(overview, "Từ ngày", filter.from().toString());
            row(overview, "Đến ngày", filter.to().toString());
            row(overview, "Doanh nghiệp", filter.companyId());
            row(overview, "JD", filter.jobId());
            row(overview, "Khóa", filter.courseName());
            row(overview, "Chỉ số", "Số lượng");
            for (Step step : Step.values()) row(overview, label(step), report.totals().at(step));

            row(overview, "Chuyển đổi", "Tử số", "Mẫu số", "Tỷ lệ", "Đơn vị");
            for (var pair : report.conversions()) {
                boolean percent = pair.unit() == Unit.PERCENT;
                if (!percent && !includeViewConversion) continue;
                row(overview, percent ? label(pair.fromStep()) + " → " + label(pair.toStep()) : "Đơn trên 100 lượt xem",
                    pair.numerator(), pair.denominator(), pair.rate(), percent ? "%" : "đơn/100 lượt xem");
            }

            header(overview, "Ngày");
            for (var item : report.byDay()) counts(overview, item.counts(), item.day().toString());

            Sheet jobs = book.createSheet("Theo JD");
            header(jobs, "JD", "Doanh nghiệp");
            for (var item : report.byJob()) counts(jobs, item.counts(), item.jobTitle(), item.companyName());

            Sheet companies = book.createSheet("Theo doanh nghiệp");
            header(companies, "Doanh nghiệp");
            for (var item : report.byCompany()) counts(companies, item.counts(), item.companyName());

            for (Sheet sheet : book) {
                for (int col = 0; col < 7; col++) sheet.setColumnWidth(col, (col == 0 ? 35 : 22) * 256);
            }
            book.write(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void header(Sheet sheet, Object... prefix) {
        var values = new Object[prefix.length + METRICS.length];
        System.arraycopy(prefix, 0, values, 0, prefix.length);
        System.arraycopy(METRICS, 0, values, prefix.length, METRICS.length);
        row(sheet, values);
    }

    private static void counts(Sheet sheet, Counts counts, Object... prefix) {
        var values = new Object[prefix.length + METRICS.length];
        System.arraycopy(prefix, 0, values, 0, prefix.length);
        for (Step step : Step.values()) values[prefix.length + step.ordinal()] = counts.at(step);
        row(sheet, values);
    }

    private static String label(Step step) {
        return METRICS[step.ordinal()];
    }

    private static void row(Sheet sheet, Object... values) {
        var row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int i = 0; i < values.length; i++) {
            var cell = row.createCell(i);
            if (values[i] instanceof Number number) cell.setCellValue(number.doubleValue());
            else if (values[i] != null) cell.setCellValue(values[i].toString());
        }
    }
}
