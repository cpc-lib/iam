package com.enterprise.iam.audit.application.port.out;

/**
 * Result produced by an {@link AuditArchiveWriter}: the serialized Parquet bytes
 * and the number of rows written into them.
 */
public record ArchiveArtifact(byte[] content, long rowCount) {

    public ArchiveArtifact {
        if (content == null) {
            throw new IllegalArgumentException("content must not be null");
        }
        if (rowCount < 0) {
            throw new IllegalArgumentException("rowCount must not be negative");
        }
    }
}
