package com.enterprise.iam.file.infrastructure.storage;

import com.enterprise.iam.file.application.port.out.FileObjectStoragePort;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

import java.net.URI;
import java.util.Objects;

/**
 * Production {@link FileObjectStoragePort} built on the vendor-neutral AWS SDK v2 S3 client
 * targeting RustFS (and any S3-compatible object store, DEF-015). S3 delete semantics make
 * removing an already-absent object an idempotent no-op, matching SPEC 35 §73/§74.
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
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(pathStyleAccess)
                        .build())
                .build();
        return new S3CompatibleStorageAdapter(s3Client);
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
