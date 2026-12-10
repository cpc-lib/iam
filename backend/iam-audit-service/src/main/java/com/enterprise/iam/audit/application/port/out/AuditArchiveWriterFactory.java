package com.enterprise.iam.audit.application.port.out;

/**
 * Creates a fresh {@link AuditArchiveWriter} for each export, keeping the
 * use case free of any serialization lifecycle state.
 */
public interface AuditArchiveWriterFactory {

    AuditArchiveWriter newWriter();
}
