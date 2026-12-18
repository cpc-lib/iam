package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileUploadPartRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.application.service.AbortFileUploadSessionUseCase;
import cc.ivera.iam.file.application.service.CompleteFileUploadUseCase;
import cc.ivera.iam.file.application.service.CreateFileUploadSessionUseCase;
import cc.ivera.iam.file.application.service.GetFileUploadSessionUseCase;
import cc.ivera.iam.file.application.service.ReportFileUploadPartUseCase;
import cc.ivera.iam.file.application.service.SignPartUploadUseCase;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * 文件上传会话用例装配（创建、分片签名、分片上报、完成与中止）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileUploadConfiguration {

    @Bean
    public CreateFileUploadSessionUseCase createFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock fileClock,
            @Value("${iam.file.storage.bucket-name:iam-file-local}") String bucketName,
            FileObjectStoragePort fileObjectStoragePort,
            TenantQuotaEnforcementPort tenantQuotaEnforcementPort,
            ObjectProvider<TransactionTemplate> fileTransactionTemplate) {
        return new CreateFileUploadSessionUseCase(
                sessionRepository,
                fileObjectRepository,
                fileRepository,
                idGenerator,
                fileClock,
                bucketName,
                fileObjectStoragePort,
                tenantQuotaEnforcementPort,
                fileTransactionTemplate.getIfAvailable());
    }

    @Bean
    public SignPartUploadUseCase signPartUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            Clock fileClock,
            ObjectUrlSignerPort objectUrlSignerPort) {
        return new SignPartUploadUseCase(sessionRepository, fileClock, objectUrlSignerPort);
    }

    @Bean
    public ReportFileUploadPartUseCase reportFileUploadPartUseCase(
            FileUploadPartRepository partRepository,
            FileUploadSessionRepository sessionRepository,
            PositiveIdGenerator idGenerator,
            Clock fileClock) {
        return new ReportFileUploadPartUseCase(partRepository, sessionRepository, idGenerator, fileClock);
    }

    @Bean
    public CompleteFileUploadUseCase completeFileUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            FileObjectStoragePort fileObjectStoragePort,
            TenantQuotaEnforcementPort tenantQuotaEnforcementPort,
            Clock fileClock,
            ObjectProvider<TransactionTemplate> fileTransactionTemplate) {
        return new CompleteFileUploadUseCase(
                sessionRepository,
                fileObjectRepository,
                fileRepository,
                idGenerator,
                fileObjectStoragePort,
                tenantQuotaEnforcementPort,
                fileClock,
                fileTransactionTemplate.getIfAvailable());
    }

    @Bean
    public GetFileUploadSessionUseCase getFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileUploadPartRepository partRepository) {
        return new GetFileUploadSessionUseCase(sessionRepository, partRepository);
    }

    @Bean
    public AbortFileUploadSessionUseCase abortFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectStoragePort fileObjectStoragePort,
            TenantQuotaEnforcementPort tenantQuotaEnforcementPort) {
        return new AbortFileUploadSessionUseCase(
                sessionRepository, fileObjectStoragePort, tenantQuotaEnforcementPort);
    }
}
