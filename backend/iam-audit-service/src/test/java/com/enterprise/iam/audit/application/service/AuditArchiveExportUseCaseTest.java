package com.enterprise.iam.audit.application.service;

import com.enterprise.iam.audit.application.command.AuditArchiveExportCommand;
import com.enterprise.iam.audit.application.port.out.ArchiveArtifact;
import com.enterprise.iam.audit.application.port.out.AuditArchiveDataPort;
import com.enterprise.iam.audit.application.port.out.AuditArchiveUploader;
import com.enterprise.iam.audit.application.port.out.AuditArchiveWriter;
import com.enterprise.iam.audit.application.port.out.AuditArchiveWriterFactory;
import com.enterprise.iam.audit.domain.model.AuditArchiveExportSummary;
import com.enterprise.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import com.enterprise.iam.audit.domain.model.AuditArchiveRow;
import com.enterprise.iam.audit.domain.model.AuditArchiveWindowExceededException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Orchestration tests for {@link AuditArchiveExportUseCase}: Fail-Closed gating,
 * paged streaming, object-key construction, and the empty-window case (DEF-052).
 */
class AuditArchiveExportUseCaseTest {

    private static final Instant FROM = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-01-02T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void failClosedWhenPipelineDisabled() {
        AuditArchiveDataPort dataPort = mock(AuditArchiveDataPort.class);
        AuditArchiveUploader uploader = mock(AuditArchiveUploader.class);
        AuditArchiveExportUseCase useCase = new AuditArchiveExportUseCase(
                dataPort, mock(AuditArchiveWriterFactory.class), uploader,
                false, 100, 10, "parquet", "bucket", CLOCK);

        assertThatThrownBy(() -> useCase.export(new AuditArchiveExportCommand(42L, FROM, TO)))
                .isInstanceOf(AuditArchiveNotConfiguredException.class);

        verify(dataPort, never()).fetchRows(anyLong(), any(), any(), anyInt(), anyLong());
        verify(uploader, never()).upload(any(), any());
    }

    @Test
    void streamsPagedRowsAndUploadsArtifact() {
        AuditArchiveDataPort dataPort = mock(AuditArchiveDataPort.class);
        when(dataPort.fetchRows(anyLong(), any(), any(), anyInt(), anyLong()))
                .thenAnswer(inv -> {
                    long offset = inv.getArgument(4);
                    if (offset == 0L) {
                        return rows(10);
                    }
                    if (offset == 10L) {
                        return rows(3);
                    }
                    return List.<AuditArchiveRow>of();
                });

        CountingWriter writer = new CountingWriter();
        AuditArchiveWriterFactory writerFactory = mock(AuditArchiveWriterFactory.class);
        when(writerFactory.newWriter()).thenReturn(writer);

        AuditArchiveUploader uploader = mock(AuditArchiveUploader.class);
        when(uploader.upload(any(), any())).thenAnswer(inv -> "s3://bucket/" + inv.getArgument(0));

        AuditArchiveExportUseCase useCase = new AuditArchiveExportUseCase(
                dataPort, writerFactory, uploader, true, 100, 10, "parquet", "bucket", CLOCK);

        AuditArchiveExportSummary summary = useCase.export(new AuditArchiveExportCommand(42L, FROM, TO));

        assertThat(summary.tenantId()).isEqualTo(42L);
        assertThat(summary.exportedCount()).isEqualTo(13L);
        assertThat(summary.olapEngine()).isEqualTo("parquet");
        assertThat(writer.written).isEqualTo(13L);

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(uploader).upload(keyCaptor.capture(), any());
        String key = keyCaptor.getValue();
        assertThat(key).startsWith("parquet/tenant=42/dt=2026-01-01/");
        assertThat(key).endsWith(".parquet");
        assertThat(key).contains("audit-" + FROM.getEpochSecond() + "-" + TO.getEpochSecond() + "-");
        assertThat(summary.storageTarget()).isEqualTo("s3://bucket/" + key);

        verify(dataPort).fetchRows(42L, FROM, TO, 10, 0L);
        verify(dataPort).fetchRows(42L, FROM, TO, 10, 10L);
        // Second page returned fewer rows than requested -> no further fetch is issued.
        verify(dataPort, times(2)).fetchRows(anyLong(), any(), any(), anyInt(), anyLong());
    }

    @Test
    void emptyWindowUploadsZeroRowArtifact() {
        AuditArchiveDataPort dataPort = mock(AuditArchiveDataPort.class);
        when(dataPort.fetchRows(anyLong(), any(), any(), anyInt(), anyLong()))
                .thenReturn(List.of());

        CountingWriter writer = new CountingWriter();
        AuditArchiveWriterFactory writerFactory = mock(AuditArchiveWriterFactory.class);
        when(writerFactory.newWriter()).thenReturn(writer);

        AuditArchiveUploader uploader = mock(AuditArchiveUploader.class);
        when(uploader.upload(any(), any())).thenReturn("s3://bucket/key.parquet");

        AuditArchiveExportUseCase useCase = new AuditArchiveExportUseCase(
                dataPort, writerFactory, uploader, true, 100, 10, "parquet", "bucket", CLOCK);

        AuditArchiveExportSummary summary = useCase.export(new AuditArchiveExportCommand(42L, FROM, TO));

        assertThat(summary.exportedCount()).isZero();
        assertThat(writer.written).isZero();
        verify(uploader).upload(any(), any());
    }

    @Test
    void rejectsInvalidTimeWindow() {
        AuditArchiveExportUseCase useCase = new AuditArchiveExportUseCase(
                mock(AuditArchiveDataPort.class), mock(AuditArchiveWriterFactory.class),
                mock(AuditArchiveUploader.class), true, 100, 10, "p", "b", CLOCK);

        assertThatThrownBy(() -> useCase.export(new AuditArchiveExportCommand(42L, TO, FROM)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failClosedWhenWindowExceedsMaxRows() {
        AuditArchiveDataPort dataPort = mock(AuditArchiveDataPort.class);
        when(dataPort.fetchRows(anyLong(), any(), any(), anyInt(), anyLong()))
                .thenAnswer(inv -> {
                    long offset = inv.getArgument(4);
                    return offset == 0L ? rows(5) : rows(1);
                });
        AuditArchiveWriter writer = mock(AuditArchiveWriter.class);
        AuditArchiveWriterFactory writerFactory = mock(AuditArchiveWriterFactory.class);
        when(writerFactory.newWriter()).thenReturn(writer);
        AuditArchiveUploader uploader = mock(AuditArchiveUploader.class);

        AuditArchiveExportUseCase useCase = new AuditArchiveExportUseCase(
                dataPort, writerFactory, uploader, true, 5, 5, "p", "b", CLOCK);

        assertThatThrownBy(() -> useCase.export(new AuditArchiveExportCommand(42L, FROM, TO)))
                .isInstanceOf(AuditArchiveWindowExceededException.class);
        verify(uploader, never()).upload(any(), any());
    }

    @Test
    void succeedsWhenRowCountExactlyEqualsMaxRows() {
        AuditArchiveDataPort dataPort = mock(AuditArchiveDataPort.class);
        when(dataPort.fetchRows(anyLong(), any(), any(), anyInt(), anyLong()))
                .thenAnswer(inv -> {
                    long offset = inv.getArgument(4);
                    return offset == 0L ? rows(5) : List.<AuditArchiveRow>of();
                });
        AuditArchiveWriter writer = mock(AuditArchiveWriter.class);
        AuditArchiveWriterFactory writerFactory = mock(AuditArchiveWriterFactory.class);
        when(writerFactory.newWriter()).thenReturn(writer);
        when(writer.finish()).thenReturn(new ArchiveArtifact(new byte[]{1}, 5));
        AuditArchiveUploader uploader = mock(AuditArchiveUploader.class);
        when(uploader.upload(any(), any())).thenReturn("s3://bucket/key.parquet");

        AuditArchiveExportUseCase useCase = new AuditArchiveExportUseCase(
                dataPort, writerFactory, uploader, true, 5, 5, "p", "b", CLOCK);

        AuditArchiveExportSummary summary = useCase.export(new AuditArchiveExportCommand(42L, FROM, TO));
        assertThat(summary.exportedCount()).isEqualTo(5L);
        verify(uploader).upload(any(), any());
    }

    private static List<AuditArchiveRow> rows(int count) {
        List<AuditArchiveRow> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new AuditArchiveRow(
                    1000L + i, 42L, 2001L, "LOGIN", "user", 2001L, "{}",
                    FROM.plusSeconds(i), "iam-auth-service", (long) (5000 + i)));
        }
        return list;
    }

    private static final class CountingWriter implements AuditArchiveWriter {
        long written;

        @Override
        public void write(AuditArchiveRow row) {
            written++;
        }

        @Override
        public ArchiveArtifact finish() {
            return new ArchiveArtifact(new byte[]{1, 2, 3}, written);
        }
    }
}
