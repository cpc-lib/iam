package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.domain.model.FileAccessMode;

import java.time.Duration;

/**
 * Outbound port for issuing short-lived pre-signed object storage URLs for part uploads
 * and authorized file downloads/previews (DEF-025 / DEF-064).
 */
public interface ObjectUrlSignerPort {

    /**
     * Generates a pre-signed PUT URL for uploading a single object or part without a remote uploadId.
     */
    String signPartUploadUrl(
            String bucketName,
            String objectKey,
            long uploadId,
            int partNumber,
            Duration ttl);

    /**
     * Generates a pre-signed URL for uploading a multipart part using the remote S3/RustFS
     * {@code storageUploadId}, or a direct PUT to {@code objectKey} when {@code storageUploadId}
     * is absent (single-part upload, DEF-064).
     */
    default String signPartUploadUrl(
            String bucketName,
            String objectKey,
            String storageUploadId,
            long uploadId,
            int partNumber,
            Duration ttl) {
        return signPartUploadUrl(bucketName, objectKey, uploadId, partNumber, ttl);
    }

    default String signPartUploadUrl(
            String bucketName,
            String objectKey,
            String storageUploadId,
            long uploadId,
            int partNumber,
            long expectedSize,
            Duration ttl) {
        return signPartUploadUrl(bucketName, objectKey, storageUploadId, uploadId, partNumber, ttl);
    }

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

    /**
     * OPT-FILE-03: Overload carrying original filename and validated MIME type for RFC 5987
     * Content-Disposition and safe inline preview rendering.
     */
    default String signObjectDownloadUrl(
            String bucketName,
            String objectKey,
            long fileId,
            long auditId,
            FileAccessMode mode,
            Duration ttl,
            String originalFileName,
            String contentType) {
        return signObjectDownloadUrl(bucketName, objectKey, fileId, auditId, mode, ttl);
    }
}
