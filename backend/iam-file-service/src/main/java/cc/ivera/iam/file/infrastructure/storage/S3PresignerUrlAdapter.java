package cc.ivera.iam.file.infrastructure.storage;

import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.file.domain.model.FileAccessMode;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/**
 * Production {@link ObjectUrlSignerPort} backed by AWS SDK v2 {@link S3Presigner}
 * issuing real AWS SigV4 pre-signed UploadPart/PutObject/GetObject URLs against
 * RustFS or any S3-compatible object store (DEF-025 / DEF-064).
 */
public final class S3PresignerUrlAdapter implements ObjectUrlSignerPort, AutoCloseable {

    private final S3Presigner presigner;

    public S3PresignerUrlAdapter(S3Presigner presigner) {
        this.presigner = Objects.requireNonNull(presigner, "presigner must not be null");
    }

    public static S3PresignerUrlAdapter create(
            String endpoint,
            String region,
            String accessKey,
            String secretKey,
            boolean pathStyleAccess) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalStateException("S3/RustFS endpoint is required when presigning is enabled");
        }
        if (accessKey == null || accessKey.isBlank() || secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("S3/RustFS access-key and secret-key are required when presigning is enabled");
        }
        String resolvedRegion = (region == null || region.isBlank()) ? "us-east-1" : region.trim();
        S3Presigner presigner = S3Presigner.builder()
                .endpointOverride(URI.create(endpoint.trim()))
                .region(Region.of(resolvedRegion))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey.trim(), secretKey.trim())))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(pathStyleAccess)
                        .build())
                .build();
        return new S3PresignerUrlAdapter(presigner);
    }

    @Override
    public String signPartUploadUrl(
            String bucketName,
            String objectKey,
            long uploadId,
            int partNumber,
            Duration ttl) {
        return signPartUploadUrl(bucketName, objectKey, null, uploadId, partNumber, ttl);
    }

    @Override
    public String signPartUploadUrl(
            String bucketName,
            String objectKey,
            String storageUploadId,
            long uploadId,
            int partNumber,
            Duration ttl) {
        return signPartUploadUrl(bucketName, objectKey, storageUploadId, uploadId, partNumber, 0L, ttl);
    }

    @Override
    public String signPartUploadUrl(
            String bucketName,
            String objectKey,
            String storageUploadId,
            long uploadId,
            int partNumber,
            long expectedSize,
            Duration ttl) {
        requireTarget(bucketName, objectKey, ttl);
        if (storageUploadId != null && !storageUploadId.isBlank() && !storageUploadId.startsWith("upload-")) {
            UploadPartRequest.Builder uploadPartBuilder = UploadPartRequest.builder()
                    .bucket(bucketName)
                    .key(objectKey)
                    .uploadId(storageUploadId)
                    .partNumber(partNumber);
            if (expectedSize > 0) {
                uploadPartBuilder.contentLength(expectedSize);
            }
            UploadPartPresignRequest presignRequest = UploadPartPresignRequest.builder()
                    .signatureDuration(ttl)
                    .uploadPartRequest(uploadPartBuilder.build())
                    .build();
            return presigner.presignUploadPart(presignRequest).url().toString();
        }
        // Single-part small-file upload writes directly to objectKey so GET download matches 1:1 (DEF-064 / DEF-119).
        PutObjectRequest.Builder putBuilder = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .contentType("application/octet-stream");
        if (expectedSize > 0) {
            putBuilder.contentLength(expectedSize);
        }
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .putObjectRequest(putBuilder.build())
                .build();
        return presigner.presignPutObject(presignRequest).url().toString();
    }

    @Override
    public String signObjectDownloadUrl(
            String bucketName,
            String objectKey,
            long fileId,
            long auditId,
            FileAccessMode mode,
            Duration ttl) {
        return signObjectDownloadUrl(bucketName, objectKey, fileId, auditId, mode, ttl, null, null);
    }

    @Override
    public String signObjectDownloadUrl(
            String bucketName,
            String objectKey,
            long fileId,
            long auditId,
            FileAccessMode mode,
            Duration ttl,
            String originalFileName,
            String contentType) {
        requireTarget(bucketName, objectKey, ttl);
        GetObjectRequest.Builder getBuilder = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey);
        if (mode == FileAccessMode.SANDBOX_PREVIEW) {
            String safePreviewMime = resolveSafePreviewMime(contentType);
            if (safePreviewMime != null) {
                getBuilder.responseContentDisposition(buildContentDisposition("inline", originalFileName));
                getBuilder.responseContentType(safePreviewMime);
            } else {
                // Fail-Closed: force attachment for non-allowlisted MIME (blocks HTML/SVG XSS).
                getBuilder.responseContentDisposition(buildContentDisposition("attachment", originalFileName));
            }
        } else {
            getBuilder.responseContentDisposition(buildContentDisposition("attachment", originalFileName));
        }
        GetObjectRequest getObjectRequest = getBuilder.build();
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .getObjectRequest(getObjectRequest)
                .build();
        return presigner.presignGetObject(presignRequest).url().toString();
    }

    /** OPT-FILE-03: RFC 5987 Content-Disposition preserving UTF-8 / CJK filenames safely. */
    public static String buildContentDisposition(String dispositionType, String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return dispositionType;
        }
        String sanitized = originalFileName.replace("\r", "").replace("\n", "").replace("\"", "").trim();
        if (sanitized.isEmpty()) {
            return dispositionType;
        }
        String asciiFallback = sanitized.replaceAll("[^\\x20-\\x7E]", "_");
        if (asciiFallback.isBlank()) {
            asciiFallback = "download";
        }
        String encoded = java.net.URLEncoder.encode(sanitized, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
        return dispositionType + "; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encoded;
    }

    /** OPT-FILE-03: Strict safe MIME allowlist for inline sandbox preview (blocks HTML/JS/SVG XSS). */
    public static String resolveSafePreviewMime(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        String lower = contentType.trim().toLowerCase(java.util.Locale.ROOT);
        int semi = lower.indexOf(';');
        if (semi > 0) {
            lower = lower.substring(0, semi).trim();
        }
        if (lower.equals("application/pdf")
                || lower.equals("text/plain")
                || lower.equals("image/png")
                || lower.equals("image/jpeg")
                || lower.equals("image/gif")
                || lower.equals("image/webp")) {
            return lower;
        }
        return null;
    }

    private void requireTarget(String bucketName, String objectKey, Duration ttl) {
        if (bucketName == null || bucketName.isBlank()) {
            throw new IllegalArgumentException("bucketName must not be blank");
        }
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("objectKey must not be blank");
        }
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
    }

    @Override
    public void close() {
        presigner.close();
    }
}
