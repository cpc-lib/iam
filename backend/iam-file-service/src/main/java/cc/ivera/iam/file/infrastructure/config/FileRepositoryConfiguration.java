package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.file.application.port.out.FileGovernanceRepository;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FilePurgeRepository;
import cc.ivera.iam.file.application.port.out.FileReferenceRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileScanRepository;
import cc.ivera.iam.file.application.port.out.FileUploadPartRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.QuotaReconcileRepository;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.application.port.out.UploadSessionReaperRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileGovernanceRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileObjectRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFilePurgeRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileReferenceRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileScanRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileUploadPartRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcFileUploadSessionRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcQuotaReconcileRepository;
import cc.ivera.iam.file.infrastructure.persistence.JdbcTenantQuotaEnforcementAdapter;
import cc.ivera.iam.file.infrastructure.persistence.JdbcUploadSessionReaperRepository;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * 文件服务出站仓储适配器装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileRepositoryConfiguration {

    @Bean
    public FileUploadSessionRepository fileUploadSessionRepository(FilePersistenceMapper mapper) {
        return new JdbcFileUploadSessionRepository(mapper);
    }

    @Bean
    public FileUploadPartRepository fileUploadPartRepository(FilePersistenceMapper mapper) {
        return new JdbcFileUploadPartRepository(mapper);
    }

    @Bean
    public FileObjectRepository fileObjectRepository(FilePersistenceMapper mapper) {
        return new JdbcFileObjectRepository(mapper);
    }

    @Bean
    public FileRepository fileRepository(FilePersistenceMapper mapper) {
        return new JdbcFileRepository(mapper);
    }

    @Bean
    public FileReferenceRepository fileReferenceRepository(FilePersistenceMapper mapper) {
        return new JdbcFileReferenceRepository(mapper);
    }

    @Bean
    public TenantQuotaEnforcementPort tenantQuotaEnforcementPort(
            FilePersistenceMapper mapper, Clock fileClock) {
        return new JdbcTenantQuotaEnforcementAdapter(mapper, fileClock);
    }

    @Bean
    public FileScanRepository fileScanRepository(
            FilePersistenceMapper mapper, PositiveIdGenerator idGenerator) {
        return new JdbcFileScanRepository(mapper, idGenerator);
    }

    @Bean
    public UploadSessionReaperRepository uploadSessionReaperRepository(FilePersistenceMapper mapper) {
        return new JdbcUploadSessionReaperRepository(mapper);
    }

    @Bean
    public QuotaReconcileRepository quotaReconcileRepository(FilePersistenceMapper mapper) {
        return new JdbcQuotaReconcileRepository(mapper);
    }

    @Bean
    public FilePurgeRepository filePurgeRepository(
            FilePersistenceMapper mapper,
            ObjectProvider<TransactionTemplate> fileTransactionTemplate) {
        return new JdbcFilePurgeRepository(mapper, fileTransactionTemplate.getIfAvailable());
    }

    @Bean
    public FileGovernanceRepository fileGovernanceRepository(FilePersistenceMapper mapper) {
        return new JdbcFileGovernanceRepository(mapper);
    }
}
