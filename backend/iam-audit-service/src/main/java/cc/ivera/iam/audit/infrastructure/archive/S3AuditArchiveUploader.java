package cc.ivera.iam.audit.infrastructure.archive;

import cc.ivera.iam.audit.application.port.out.AuditArchiveUploader;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/**
 * Uploads archive bytes to RustFS via the AWS SDK v2 S3 client, using path-style
 * access for on-prem / MinIO-compatible endpoints. The client is built lazily on
 * first upload so that bean assembly (and tests with disabled config) never
 * contact the network.
 */
public final class S3AuditArchiveUploader implements AuditArchiveUploader, AutoCloseable {

    private final AuditArchiveProperties properties;
    private volatile S3Client client;

    public S3AuditArchiveUploader(AuditArchiveProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public String upload(String objectKey, byte[] content) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(content, "content must not be null");
        S3Client s3 = client();
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(properties.getBucket())
                .key(objectKey)
                .contentType("application/vnd.apache.parquet")
                .contentLength((long) content.length)
                .build();
        s3.putObject(request, RequestBody.fromBytes(content));
        return "s3://" + properties.getBucket() + "/" + objectKey;
    }

    private S3Client client() {
        S3Client existing = client;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (client == null) {
                client = buildClient();
            }
            return client;
        }
    }

    private S3Client buildClient() {
        var builder = S3Client.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey())))
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallAttemptTimeout(Duration.ofSeconds(20))
                        .apiCallTimeout(Duration.ofSeconds(60))
                        .build());
        String endpoint = properties.getEndpoint();
        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint.trim()));
        }
        if (properties.isPathStyleAccess()) {
            builder.serviceConfiguration(S3Configuration.builder()
                    .pathStyleAccessEnabled(true)
                    .build());
        }
        return builder.build();
    }

    @Override
    public void close() {
        S3Client existing = this.client;
        if (existing != null) {
            existing.close();
        }
    }
}
