package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.AuditArchiveRow;

/**
 * Streaming Parquet writer. One instance is created per export by
 * {@link AuditArchiveWriterFactory} so concurrent exports never share state.
 */
public interface AuditArchiveWriter extends AutoCloseable {

    void write(AuditArchiveRow row);

    /**
     * Flushes and closes the writer, then returns the serialized artifact.
     * Must be called exactly once; it is idempotent enough to tolerate a
     * second call being a no-op rather than throwing.
     */
    ArchiveArtifact finish();

    @Override
    default void close() {
        // default no-op for test doubles
    }
}
