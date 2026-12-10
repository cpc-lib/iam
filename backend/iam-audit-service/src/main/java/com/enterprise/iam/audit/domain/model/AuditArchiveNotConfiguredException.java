package com.enterprise.iam.audit.domain.model;

/**
 * Raised when archive export is invoked while the real Parquet -> RustFS pipeline
 * is disabled (no endpoint / credentials configured). Fail-Closed: the caller
 * must surface this as 503 rather than silently skipping the export.
 */
public class AuditArchiveNotConfiguredException extends RuntimeException {

    public AuditArchiveNotConfiguredException() {
        super("audit cold archive pipeline is not configured");
    }

    public AuditArchiveNotConfiguredException(String message) {
        super(message);
    }
}
