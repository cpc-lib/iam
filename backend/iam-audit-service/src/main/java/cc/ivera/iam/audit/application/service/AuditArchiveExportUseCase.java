package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.command.AuditArchiveExportCommand;
import cc.ivera.iam.audit.application.port.out.ArchiveArtifact;
import cc.ivera.iam.audit.application.port.out.AuditArchiveDataPort;
import cc.ivera.iam.audit.application.port.out.AuditArchiveUploader;
import cc.ivera.iam.audit.application.port.out.AuditArchiveWriter;
import cc.ivera.iam.audit.application.port.out.AuditArchiveWriterFactory;
import cc.ivera.iam.audit.domain.model.AuditArchiveExportSummary;
import cc.ivera.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import cc.ivera.iam.audit.domain.model.AuditArchiveRow;
import cc.ivera.iam.audit.domain.model.AuditArchiveWindowExceededException;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Real audit cold-archive use case: streams rows for a tenant/time window,
 * serializes them to Parquet, and uploads the artifact to RustFS (S3).
 * Fail-Closed: when the pipeline is disabled it throws
 * {@link AuditArchiveNotConfiguredException} rather than writing nothing.
 */
public final class AuditArchiveExportUseCase {

    private static final String OLAP_ENGINE = "parquet";

    private final AuditArchiveDataPort dataPort;
    private final AuditArchiveWriterFactory writerFactory;
    private final AuditArchiveUploader uploader;
    private final boolean enabled;
    private final int maxRows;
    private final int pageSize;
    private final String keyPrefix;
    private final String bucket;
    private final Clock clock;

    public AuditArchiveExportUseCase(
            AuditArchiveDataPort dataPort,
            AuditArchiveWriterFactory writerFactory,
            AuditArchiveUploader uploader,
            boolean enabled,
            int maxRows,
            int pageSize,
            String keyPrefix,
            String bucket,
            Clock clock) {
        this.dataPort = Objects.requireNonNull(dataPort, "dataPort must not be null");
        this.writerFactory = Objects.requireNonNull(writerFactory, "writerFactory must not be null");
        this.uploader = Objects.requireNonNull(uploader, "uploader must not be null");
        this.enabled = enabled;
        if (maxRows <= 0) {
            throw new IllegalArgumentException("maxRows must be positive");
        }
        this.maxRows = maxRows;
        if (pageSize <= 0) {
            throw new IllegalArgumentException("pageSize must be positive");
        }
        this.pageSize = pageSize;
        this.keyPrefix = Objects.requireNonNull(keyPrefix, "keyPrefix must not be null");
        this.bucket = Objects.requireNonNull(bucket, "bucket must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public AuditArchiveExportSummary export(AuditArchiveExportCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (!enabled) {
            throw new AuditArchiveNotConfiguredException();
        }

        ArchiveArtifact artifact;
        try (AuditArchiveWriter writer = writerFactory.newWriter()) {
            long written = 0;
            long offset = 0;
            while (written < maxRows) {
                int fetch = (int) Math.min(pageSize, maxRows - written);
                List<AuditArchiveRow> page = dataPort.fetchRows(
                        command.tenantId(), command.from(), command.to(), fetch, offset);
                if (page.isEmpty()) {
                    break;
                }
                for (AuditArchiveRow row : page) {
                    writer.write(row);
                    written++;
                }
                offset += page.size();
                if (page.size() < fetch) {
                    break;
                }
            }
            if (written >= maxRows
                    && !dataPort.fetchRows(command.tenantId(), command.from(), command.to(), 1, maxRows).isEmpty()) {
                throw new AuditArchiveWindowExceededException(maxRows);
            }
            artifact = writer.finish();
        }
        String objectKey = buildObjectKey(command);
        String location = uploader.upload(objectKey, artifact.content());
        return new AuditArchiveExportSummary(
                command.tenantId(),
                artifact.rowCount(),
                location,
                OLAP_ENGINE,
                java.time.Instant.now(clock));
    }

    private String buildObjectKey(AuditArchiveExportCommand command) {
        String day = DateTimeFormatter.ISO_LOCAL_DATE.format(
                command.from().atZone(clock.getZone()));
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String prefix = keyPrefix.isBlank() ? "" : (keyPrefix.endsWith("/") ? keyPrefix : keyPrefix + "/");
        return prefix
                + "tenant=" + command.tenantId() + "/"
                + "dt=" + day + "/"
                + "audit-" + command.from().getEpochSecond()
                + "-" + command.to().getEpochSecond()
                + "-" + suffix + ".parquet";
    }
}
