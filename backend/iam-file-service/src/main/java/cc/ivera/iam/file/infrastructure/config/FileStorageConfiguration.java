package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.file.infrastructure.storage.LoggingNoopStorageAdapter;
import cc.ivera.iam.file.infrastructure.storage.S3CompatibleStorageAdapter;
import cc.ivera.iam.file.infrastructure.storage.S3PresignerUrlAdapter;
import cc.ivera.iam.file.infrastructure.storage.StaticObjectUrlSignerAdapter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 文件对象存储与 URL 签名适配器装配（noop / RustFS / S3）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileStorageConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ObjectUrlSignerPort objectUrlSignerPort(
            FileWorkerProperties properties,
            @Value("${iam.file.storage.public-endpoint:https://storage.local}") String publicEndpoint) {
        String storage = properties.getPurge().getStorage();
        if ("noop".equalsIgnoreCase(storage)) {
            return new StaticObjectUrlSignerAdapter(publicEndpoint + "/upload", publicEndpoint + "/download");
        }
        if ("rustfs".equalsIgnoreCase(storage) || "s3".equalsIgnoreCase(storage)) {
            FileWorkerProperties.S3 s3 = properties.getPurge().getS3();
            String signingEndpoint = (publicEndpoint != null
                    && !publicEndpoint.isBlank()
                    && !"https://storage.local".equalsIgnoreCase(publicEndpoint.trim()))
                    ? publicEndpoint.trim()
                    : s3.getEndpoint();
            return S3PresignerUrlAdapter.create(
                    signingEndpoint,
                    s3.getRegion(),
                    s3.getAccessKey(),
                    s3.getSecretKey(),
                    s3.isPathStyleAccess());
        }
        throw new IllegalStateException(
                "unsupported iam.file.purge.storage for URL signing: " + storage + " (supports: noop, rustfs, s3)");
    }

    @Bean
    @ConditionalOnMissingBean
    public FileObjectStoragePort fileObjectStoragePort(FileWorkerProperties properties) {
        String storage = properties.getPurge().getStorage();
        if ("noop".equalsIgnoreCase(storage)) {
            // DEV: logs "would delete objectKey"; no real remote delete happens.
            return new LoggingNoopStorageAdapter();
        }
        if ("rustfs".equalsIgnoreCase(storage) || "s3".equalsIgnoreCase(storage)) {
            FileWorkerProperties.S3 s3 = properties.getPurge().getS3();
            return S3CompatibleStorageAdapter.create(
                    s3.getEndpoint(),
                    s3.getRegion(),
                    s3.getAccessKey(),
                    s3.getSecretKey(),
                    s3.isPathStyleAccess());
        }
        throw new IllegalStateException(
                "unsupported iam.file.purge.storage: " + storage + " (supports: noop, rustfs, s3)");
    }
}
