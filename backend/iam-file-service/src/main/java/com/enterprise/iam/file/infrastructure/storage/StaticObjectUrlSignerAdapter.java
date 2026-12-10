package com.enterprise.iam.file.infrastructure.storage;

import com.enterprise.iam.file.application.port.out.ObjectUrlSignerPort;
import com.enterprise.iam.file.domain.model.FileAccessMode;

import java.time.Duration;

/**
 * Development / noop {@link ObjectUrlSignerPort} that emits deterministic local URLs
 * without requiring an external S3/RustFS endpoint.
 */
public final class StaticObjectUrlSignerAdapter implements ObjectUrlSignerPort {

    private static final String DEFAULT_UPLOAD_BASE = "https://storage.local/upload";
    private static final String DEFAULT_DOWNLOAD_BASE = "https://storage.local/download";

    private final String uploadBaseUrl;
    private final String downloadBaseUrl;

    public StaticObjectUrlSignerAdapter(String uploadBaseUrl, String downloadBaseUrl) {
        this.uploadBaseUrl = (uploadBaseUrl == null || uploadBaseUrl.isBlank())
                ? DEFAULT_UPLOAD_BASE
                : uploadBaseUrl.trim().replaceAll("/+$", "");
        this.downloadBaseUrl = (downloadBaseUrl == null || downloadBaseUrl.isBlank())
                ? DEFAULT_DOWNLOAD_BASE
                : downloadBaseUrl.trim().replaceAll("/+$", "");
    }

    @Override
    public String signPartUploadUrl(
            String bucketName,
            String objectKey,
            long uploadId,
            int partNumber,
            Duration ttl) {
        return uploadBaseUrl + "/" + uploadId + "/" + partNumber
                + "?token=" + Long.toUnsignedString(uploadId) + "-" + partNumber;
    }

    @Override
    public String signObjectDownloadUrl(
            String bucketName,
            String objectKey,
            long fileId,
            long auditId,
            FileAccessMode mode,
            Duration ttl) {
        return downloadBaseUrl + "/" + fileId + "?audit=" + auditId + "&mode=" + mode.name();
    }
}
