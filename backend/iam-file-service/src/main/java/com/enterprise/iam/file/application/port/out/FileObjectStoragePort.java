package com.enterprise.iam.file.application.port.out;

import java.util.List;
import java.util.Objects;

/**
 * Physical object storage operations used by upload/complete/abort and purge flows.
 * Ships a logging no-op implementation (DEV default) and a vendor-neutral RustFS/S3
 * adapter backed by AWS SDK v2 (DEF-015 / DEF-064).
 */
public interface FileObjectStoragePort {

    /**
     * Permanently deletes the object. Implementations MUST throw a runtime exception when
     * the remote deletion did not succeed so the purge transaction can be retried
     * (SPEC 35 §73/§74).
     */
    void delete(String bucketName, String objectKey);

    /**
     * Whether this adapter talks to a real remote S3/RustFS object store requiring
     * remote multipart session initiation/completion and real binary upload (DEF-064).
     */
    default boolean supportsRemoteMultipart() {
        return false;
    }

    /**
     * Initiates a remote S3/RustFS multipart upload and returns the remote {@code uploadId}.
     */
    default String createMultipartUpload(String bucketName, String objectKey, String contentType) {
        return "upload-local";
    }

    /**
     * Completes a remote S3/RustFS multipart upload, assembling uploaded parts into {@code objectKey}.
     */
    default void completeMultipartUpload(
            String bucketName,
            String objectKey,
            String storageUploadId,
            List<UploadedPart> parts) {
    }

    /**
     * Aborts an in-flight remote S3/RustFS multipart upload to reclaim unmerged part storage.
     */
    default void abortMultipartUpload(String bucketName, String objectKey, String storageUploadId) {
    }

    record UploadedPart(int partNumber, String etag) {
        public UploadedPart {
            if (partNumber < 1 || partNumber > 10000) {
                throw new IllegalArgumentException("partNumber must be 1..10000");
            }
            Objects.requireNonNull(etag, "etag must not be null");
        }
    }
}
