package com.enterprise.iam.audit.application.port.out;

/**
 * Outbound port for persisting the serialized archive to cold object storage
 * (RustFS / S3). Implementations return the fully qualified location of the
 * stored object, e.g. {@code s3://bucket/key}.
 */
public interface AuditArchiveUploader {

    String upload(String objectKey, byte[] content);
}
