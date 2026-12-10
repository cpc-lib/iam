package com.enterprise.iam.file.application.port.out;

import com.enterprise.iam.file.domain.model.FileAccessMode;

import java.time.Duration;

/**
 * Outbound port for issuing short-lived pre-signed object storage URLs for part uploads
 * and authorized file downloads/previews (DEF-025).
 */
public interface ObjectUrlSignerPort {

    /**
     * Generates a pre-signed PUT URL for uploading a single part of an upload session.
     */
    String signPartUploadUrl(
            String bucketName,
            String objectKey,
            long uploadId,
            int partNumber,
            Duration ttl);

    /**
     * Generates a pre-signed GET URL for downloading or previewing a verified object.
     */
    String signObjectDownloadUrl(
            String bucketName,
            String objectKey,
            long fileId,
            long auditId,
            FileAccessMode mode,
            Duration ttl);
}
