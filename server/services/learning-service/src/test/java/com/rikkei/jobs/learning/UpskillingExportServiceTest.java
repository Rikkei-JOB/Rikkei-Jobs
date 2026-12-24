package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.learning.dto.response.UpskillingExportFile;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.service.UpskillingService;
import com.rikkei.jobs.learning.service.impl.UpskillingExportServiceImpl;
import com.rikkei.jobs.learning.util.UpskillingExcelExporter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class UpskillingExportServiceTest {

    private final UpskillingService upskillingService = mock(UpskillingService.class);
    private final UpskillingExcelExporter exporter = mock(UpskillingExcelExporter.class);

    private UpskillingExportServiceImpl service(String instant) {
        Clock clock = Clock.fixed(Instant.parse(instant), ZoneId.of("UTC"));
        return new UpskillingExportServiceImpl(upskillingService, exporter, clock);
    }

    @Test
    void buildsFileNameFromClockDate() {
        // 20:00 UTC ngày 31/12 đã là 03:00 ngày 01/01 theo giờ Việt Nam
        when(upskillingService.listAll(any(), any(), any(), any())).thenReturn(List.of());
        when(exporter.export(any())).thenReturn(new byte[] {1});

        UpskillingExportFile file = service("2026-12-31T20:00:00Z").export(null, null, null, null);

        assertThat(file.fileName()).isEqualTo("upskilling-20270101.xlsx");
    }

    @Test
    void passesFiltersToListAll() {
        when(upskillingService.listAll("Java", "L1", "IN_PROGRESS", "SK1")).thenReturn(List.of());
        when(exporter.export(any())).thenReturn(new byte[0]);

        service("2026-12-20T00:00:00Z").export("Java", "L1", "IN_PROGRESS", "SK1");

        verify(upskillingService).listAll("Java", "L1", "IN_PROGRESS", "SK1");
    }

    @Test
    void rowsEqualsListSize() {
        List<UpskillingRowResponse> list = List.of(mock(UpskillingRowResponse.class), mock(UpskillingRowResponse.class),
                mock(UpskillingRowResponse.class));
        when(upskillingService.listAll(any(), any(), any(), any())).thenReturn(list);
        when(exporter.export(list)).thenReturn(new byte[] {9});

        UpskillingExportFile file = service("2026-12-20T00:00:00Z").export(null, null, null, null);

        assertThat(file.rows()).isEqualTo(3);
        assertThat(file.content()).containsExactly(9);
    }

    @Test
    @SuppressWarnings("unchecked")
    void exporterReceivesRowsInOrder() {
        UpskillingRowResponse a = mock(UpskillingRowResponse.class);
        UpskillingRowResponse b = mock(UpskillingRowResponse.class);
        when(upskillingService.listAll(any(), any(), any(), any())).thenReturn(List.of(a, b));
        when(exporter.export(any())).thenReturn(new byte[0]);

        service("2026-12-20T00:00:00Z").export(null, null, null, null);

        ArgumentCaptor<List<UpskillingRowResponse>> captor = ArgumentCaptor.forClass(List.class);
        verify(exporter).export(captor.capture());
        assertThat(captor.getValue()).containsExactly(a, b);
    }

    @Test
    void propagatesBadRequestFromListAll() {
        when(upskillingService.listAll(any(), any(), any(), any()))
                .thenThrow(new BadRequestException("Có 6000 ứng viên khớp bộ lọc, vượt giới hạn 5000"));

        assertThatThrownBy(() -> service("2026-12-20T00:00:00Z").export(null, null, null, null))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(exporter);
    }
}
