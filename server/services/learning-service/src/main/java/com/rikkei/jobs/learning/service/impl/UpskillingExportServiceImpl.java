package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.dto.response.UpskillingExportFile;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.service.UpskillingExportService;
import com.rikkei.jobs.learning.service.UpskillingService;
import com.rikkei.jobs.learning.util.UpskillingExcelExporter;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Không dùng @Transactional: listAll có thể gọi HTTP sang hệ thống ngoài. */
@Service
public class UpskillingExportServiceImpl implements UpskillingExportService {

    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final UpskillingService upskillingService;
    private final UpskillingExcelExporter exporter;
    private final Clock clock;

    @Autowired
    public UpskillingExportServiceImpl(UpskillingService upskillingService, UpskillingExcelExporter exporter) {
        this(upskillingService, exporter, Clock.system(ZONE));
    }

    /** Dùng cho kiểm thử để cố định ngày. */
    public UpskillingExportServiceImpl(UpskillingService upskillingService, UpskillingExcelExporter exporter, Clock clock) {
        this.upskillingService = upskillingService;
        this.exporter = exporter;
        this.clock = clock;
    }

    @Override
    public UpskillingExportFile export(String courseName, String classCode, String status, String skillId) {
        List<UpskillingRowResponse> rows = upskillingService.listAll(courseName, classCode, status, skillId);
        byte[] content = exporter.export(rows);
        String fileName = "upskilling-"
                + LocalDate.now(clock.withZone(ZONE)).format(DateTimeFormatter.BASIC_ISO_DATE) + ".xlsx";
        return new UpskillingExportFile(content, fileName, rows.size());
    }
}
