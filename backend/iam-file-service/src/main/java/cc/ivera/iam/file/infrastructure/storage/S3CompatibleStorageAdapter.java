package cc.ivera.iam.file.infrastructure.storage;

import cc.ivera.iam.file.application.exception.FileContentProofException;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.core.ResponseInputStream;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.security.MessageDigest;

/**
 * Production {@link FileObjectStoragePort} built on the vendor-neutral AWS SDK v2 S3 client
 * targeting RustFS (and any S3-compatible object store, DEF-015 / DEF-064).
 */
public final class S3CompatibleStorageAdapter implements FileObjectStoragePort, AutoCloseable {

    private final S3Client client;

    public S3CompatibleStorageAdapter(S3Client client) {
        this.client = Objects.requireNonNull(client, "client must not be null");
    }

    public static S3CompatibleStorageAdapter create(
            String endpoint,
            String region,
            String accessKey,
            String secretKey,
            boolean pathStyleAccess) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalStateException("iam.file.purge.s3.endpoint is required when s3/rustfs storage is enabled");
        }
        if (accessKey == null || accessKey.isBlank() || secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("iam.file.purge.s3.access-key and secret-key are required");
        }
        String resolvedRegion = (region == null || region.isBlank()) ? "us-east-1" : region.trim();
        S3Client s3Client = S3Client.builder()
                .endpointOverride(URI.create(endpoint.trim()))
                .region(Region.of(resolvedRegion))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey.trim(), secretKey.trim())))
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallAttemptTimeout(Duration.ofSeconds(15))
                        .apiCallTimeout(Duration.ofSeconds(45))
                        .build())
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(pathStyleAccess)
                        .build())
                .build();
        return new S3CompatibleStorageAdapter(s3Client);
    }

    @Override
    public boolean supportsRemoteMultipart() {
        return true;
    }

    @Override
    public String createMultipartUpload(String bucketName, String objectKey, String contentType) {
        try {
            CreateMultipartUploadResponse response = client.createMultipartUpload(
                    CreateMultipartUploadRequest.builder()
                            .bucket(bucketName)
                            .key(objectKey)
                            .contentType(contentType == null || contentType.isBlank()
                                    ? "application/octet-stream"
                                    : contentType)
                            .build());
            if (response == null || response.uploadId() == null || response.uploadId().isBlank()) {
                throw new IllegalStateException("S3/RustFS returned empty multipart uploadId");
            }
            return response.uploadId();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "remote S3/RustFS createMultipartUpload failed for bucket=" + bucketName + " objectKey=" + objectKey, ex);
        }
    }

    @Override
    public void completeMultipartUpload(
            String bucketName,
            String objectKey,
            String storageUploadId,
            List<UploadedPart> parts) {
        if (storageUploadId == null || storageUploadId.isBlank()) {
            throw new IllegalArgumentException("storageUploadId must not be blank");
        }
        if (parts == null || parts.isEmpty()) {
            throw new IllegalArgumentException("parts must not be empty");
        }
        List<CompletedPart> completedParts = parts.stream()
                .sorted(Comparator.comparingInt(UploadedPart::partNumber))
                .map(p -> CompletedPart.builder()
                        .partNumber(p.partNumber())
                        .eTag(p.etag())
                        .build())
                .toList();
        try {
            client.completeMultipartUpload(CompleteMultipartUploadRequest.builder()
                    .bucket(bucketName)
                    .key(objectKey)
                    .uploadId(storageUploadId)
                    .multipartUpload(CompletedMultipartUpload.builder()
                            .parts(completedParts)
                            .build())
                    .build());
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "remote S3/RustFS completeMultipartUpload failed for bucket=" + bucketName + " objectKey=" + objectKey, ex);
        }
    }

    @Override
    public void verifyContentHash(
            String bucketName,
            String objectKey,
            String expectedSha256Hex,
            long expectedSize) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .build();
        try (ResponseInputStream<GetObjectResponse> object = client.getObject(request)) {
            Long contentLength = object.response().contentLength();
            if (contentLength == null || contentLength.longValue() != expectedSize) {
                throw new FileContentProofException("uploaded object size does not match the declared content");
            }
            verifyContentStream(object, expectedSha256Hex, expectedSize);
        } catch (FileContentProofException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new FileContentProofException("unable to verify uploaded content ownership", ex);
        }
    }

    static void verifyContentStream(InputStream input, String expectedSha256Hex, long expectedSize) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            long total = 0L;
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read == 0) {
                    continue;
                }
                total = Math.addExact(total, read);
                if (total > expectedSize) {
                    throw new FileContentProofException("uploaded object size exceeds the declared content size");
                }
                digest.update(buffer, 0, read);
            }
            if (total != expectedSize) {
                throw new FileContentProofException("uploaded object size does not match the declared content size");
            }
            String actualSha256 = HexFormat.of().formatHex(digest.digest());
            if (!actualSha256.equalsIgnoreCase(expectedSha256Hex)) {
                throw new FileContentProofException("uploaded object SHA-256 does not match the declared content");
            }
        } catch (FileContentProofException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new FileContentProofException("unable to calculate uploaded content proof", ex);
        }
    }

    @Override
    public void abortMultipartUpload(String bucketName, String objectKey, String storageUploadId) {
        if (storageUploadId == null || storageUploadId.isBlank()) {
            return;
        }
        try {
            client.abortMultipartUpload(AbortMultipartUploadRequest.builder()
                    .bucket(bucketName)
                    .key(objectKey)
                    .uploadId(storageUploadId)
                    .build());
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "remote S3/RustFS abortMultipartUpload failed for bucket=" + bucketName + " objectKey=" + objectKey, ex);
        }
    }

    @Override
    public void delete(String bucketName, String objectKey) {
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(objectKey)
                    .build());
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "remote S3/RustFS object delete failed for bucket=" + bucketName + " objectKey=" + objectKey, ex);
        }
    }

    @Override
    public void close() {
        client.close();
    }
}
