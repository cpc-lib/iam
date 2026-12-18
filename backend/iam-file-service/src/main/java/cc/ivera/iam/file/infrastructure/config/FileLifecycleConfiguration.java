package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.file.application.port.out.FileGovernanceRepository;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FilePurgeRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.QuotaReconcileRepository;
import cc.ivera.iam.file.application.port.out.UploadSessionReaperRepository;
import cc.ivera.iam.file.application.service.FileWatermarkAndDlpUseCase;
import cc.ivera.iam.file.application.service.PurgeReconcileUseCase;
import cc.ivera.iam.file.application.service.QuotaReconcileUseCase;
import cc.ivera.iam.file.application.service.UploadSessionReaperUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

/**
 * 文件生命周期后台用例装配（会话回收、配额对账、物理清理与脱敏水印）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileLifecycleConfiguration {

    @Bean
    public UploadSessionReaperUseCase uploadSessionReaperUseCase(
            UploadSessionReaperRepository uploadSessionReaperRepository,
            Clock fileClock,
            FileUploadSessionRepository fileUploadSessionRepository,
            FileObjectStoragePort fileObjectStoragePort) {
        return new UploadSessionReaperUseCase(
                uploadSessionReaperRepository, fileClock, fileUploadSessionRepository, fileObjectStoragePort);
    }

    @Bean
    public QuotaReconcileUseCase quotaReconcileUseCase(
            QuotaReconcileRepository quotaReconcileRepository) {
        return new QuotaReconcileUseCase(quotaReconcileRepository);
    }

    @Bean
    public PurgeReconcileUseCase purgeReconcileUseCase(
            FilePurgeRepository filePurgeRepository,
            FileObjectStoragePort fileObjectStoragePort,
            FileWorkerProperties properties,
            Clock fileClock) {
        Duration defaultRetention = Duration.ofDays(properties.getPurge().getDefaultRetentionDays());
        return new PurgeReconcileUseCase(
                filePurgeRepository, fileObjectStoragePort, fileClock, defaultRetention);
    }

    @Bean
    public FileWatermarkAndDlpUseCase fileWatermarkAndDlpUseCase(
            FileRepository fileRepository,
            FileGovernanceRepository governanceRepository,
            PositiveIdGenerator idGenerator,
            Clock fileClock,
            FileObjectStoragePort fileObjectStoragePort,
            @Value("${iam.file.watermark.hmac-secret}") String watermarkHmacSecret) {
        return new FileWatermarkAndDlpUseCase(
                fileRepository, governanceRepository, idGenerator, fileClock,
                watermarkHmacSecret, fileObjectStoragePort);
    }
}
