package com.enterprise.iam.audit.infrastructure.archive;

import com.enterprise.iam.audit.application.command.AuditArchiveExportCommand;
import com.enterprise.iam.audit.application.port.out.AuditArchiveSweepPort;
import com.enterprise.iam.audit.application.service.AuditArchiveExportUseCase;
import com.enterprise.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import com.enterprise.iam.audit.domain.model.AuditArchiveWindowExceededException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies the scheduled cold-archive sweep: per-tenant slicing around the
 * retention boundary, tolerance of oversized slices, and Fail-Closed abort when
 * the pipeline is not configured.
 */
class AuditColdArchiveJobTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-03-01T03:00:00Z"), ZoneOffset.UTC);
    private static final Instant TO = Instant.parse("2025-12-01T03:00:00Z");
    private static final Instant FROM = Instant.parse("2025-11-29T03:00:00Z");

    @Test
    void exportsRetentionWindowSlicedPerTenant() {
        AuditArchiveSweepPort sweepPort = mock(AuditArchiveSweepPort.class);
        when(sweepPort.tenantIdsWithRowsBefore(TO)).thenReturn(List.of(11L, 12L));
        AuditArchiveExportUseCase useCase = mock(AuditArchiveExportUseCase.class);

        AuditColdArchiveJob.SweepSummary summary =
                new AuditColdArchiveJob(sweepPort, useCase, CLOCK, 90, 2, 1).run();

        assertThat(summary.tenantsScanned()).isEqualTo(2);
        assertThat(summary.archivesCreated()).isEqualTo(4);
        assertThat(summary.slicesSkipped()).isZero();

        ArgumentCaptor<AuditArchiveExportCommand> captor =
                ArgumentCaptor.forClass(AuditArchiveExportCommand.class);
        verify(useCase, times(4)).export(captor.capture());
        AuditArchiveExportCommand first = captor.getAllValues().get(0);
        assertThat(first.tenantId()).isEqualTo(11L);
        assertThat(first.from()).isEqualTo(FROM);
        assertThat(first.to()).isEqualTo(FROM.plusSeconds(86_400));
        AuditArchiveExportCommand last = captor.getAllValues().get(3);
        assertThat(last.tenantId()).isEqualTo(12L);
        assertThat(last.to()).isEqualTo(TO);
    }

    @Test
    void continuesWhenOneSliceExceedsMaxRows() {
        AuditArchiveSweepPort sweepPort = mock(AuditArchiveSweepPort.class);
        when(sweepPort.tenantIdsWithRowsBefore(TO)).thenReturn(List.of(11L));
        AuditArchiveExportUseCase useCase = mock(AuditArchiveExportUseCase.class);
        when(useCase.export(any()))
                .thenThrow(new AuditArchiveWindowExceededException(100_000))
                .thenReturn(null);

        AuditColdArchiveJob.SweepSummary summary =
                new AuditColdArchiveJob(sweepPort, useCase, CLOCK, 90, 2, 1).run();

        assertThat(summary.archivesCreated()).isEqualTo(1);
        assertThat(summary.slicesSkipped()).isEqualTo(1);
    }

    @Test
    void abortsWhenPipelineNotConfigured() {
        AuditArchiveSweepPort sweepPort = mock(AuditArchiveSweepPort.class);
        when(sweepPort.tenantIdsWithRowsBefore(TO)).thenReturn(List.of(11L, 12L));
        AuditArchiveExportUseCase useCase = mock(AuditArchiveExportUseCase.class);
        when(useCase.export(any())).thenThrow(new AuditArchiveNotConfiguredException());

        AuditColdArchiveJob.SweepSummary summary =
                new AuditColdArchiveJob(sweepPort, useCase, CLOCK, 90, 2, 1).run();

        assertThat(summary.archivesCreated()).isZero();
        verify(useCase, times(1)).export(any());
    }

    @Test
    void rejectsNonPositiveWindowConfiguration() {
        AuditArchiveSweepPort sweepPort = mock(AuditArchiveSweepPort.class);
        AuditArchiveExportUseCase useCase = mock(AuditArchiveExportUseCase.class);

        assertThat(org.assertj.core.api.Assertions.catchThrowable(
                        () -> new AuditColdArchiveJob(sweepPort, useCase, CLOCK, 0, 2, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
