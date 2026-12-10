package com.enterprise.iam.audit.domain.model;

/**
 * Raised when the requested [from, to) window contains more rows than the
 * configured export cap. Fail-Closed: rather than uploading a truncated file
 * and reporting a misleading success, the export is rejected so the caller can
 * narrow the window.
 */
public class AuditArchiveWindowExceededException extends RuntimeException {

    public AuditArchiveWindowExceededException(int maxRows) {
        super("audit archive window contains more than " + maxRows
                + " rows; narrow the time window or raise iam.audit.archive.max-rows");
    }
}
