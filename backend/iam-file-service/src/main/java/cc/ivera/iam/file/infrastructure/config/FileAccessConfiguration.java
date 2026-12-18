package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileReferenceRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.application.service.AuthorizeFileDownloadUseCase;
import cc.ivera.iam.file.application.service.AuthorizeFilePreviewUseCase;
import cc.ivera.iam.file.application.service.CreateFileReferenceUseCase;
import cc.ivera.iam.file.application.service.DeleteLogicalFileUseCase;
import cc.ivera.iam.file.application.service.ListLogicalFilesUseCase;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * 文件访问用例装配（引用、下载/预览授权、列表与逻辑删除）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileAccessConfiguration {

    @Bean
    public CreateFileReferenceUseCase createFileReferenceUseCase(
            FileReferenceRepository referenceRepository,
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            ObjectProvider<TransactionTemplate> fileTransactionTemplate) {
        return new CreateFileReferenceUseCase(
                referenceRepository, fileRepository, fileObjectRepository, idGenerator,
                fileTransactionTemplate.getIfAvailable());
    }

    @Bean
    public AuthorizeFileDownloadUseCase authorizeFileDownloadUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            FileReferenceRepository fileReferenceRepository,
            PositiveIdGenerator idGenerator,
            Clock fileClock,
            ObjectUrlSignerPort objectUrlSignerPort,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new AuthorizeFileDownloadUseCase(
                fileRepository, fileObjectRepository, fileReferenceRepository, idGenerator, fileClock,
                objectUrlSignerPort, auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public AuthorizeFilePreviewUseCase authorizeFilePreviewUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            FileReferenceRepository fileReferenceRepository,
            PositiveIdGenerator idGenerator,
            Clock fileClock,
            ObjectUrlSignerPort objectUrlSignerPort,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new AuthorizeFilePreviewUseCase(
                fileRepository, fileObjectRepository, fileReferenceRepository, idGenerator, fileClock,
                objectUrlSignerPort, auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public ListLogicalFilesUseCase listLogicalFilesUseCase(FileRepository fileRepository) {
        return new ListLogicalFilesUseCase(fileRepository);
    }

    @Bean
    public DeleteLogicalFileUseCase deleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            TenantQuotaEnforcementPort tenantQuotaEnforcementPort,
            ObjectProvider<TransactionTemplate> fileTransactionTemplate,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new DeleteLogicalFileUseCase(
                fileRepository, fileObjectRepository, idGenerator, tenantQuotaEnforcementPort,
                fileTransactionTemplate.getIfAvailable(), auditEventRecorderProvider.getIfAvailable());
    }
}
