package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.application.port.out.AuditAnalyticsPort;
import cc.ivera.iam.audit.application.port.out.AuditArchiveDataPort;
import cc.ivera.iam.audit.application.port.out.AuditArchiveUploader;
import cc.ivera.iam.audit.application.port.out.AuditArchiveWriterFactory;
import cc.ivera.iam.audit.application.port.out.AuditChainPort;
import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.application.port.out.AuditRetentionPolicyRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.application.service.AuditAnalyticsUseCase;
import cc.ivera.iam.audit.application.service.AuditArchiveExportUseCase;
import cc.ivera.iam.audit.application.service.GetAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.application.service.PurgeExpiredAuditLogsUseCase;
import cc.ivera.iam.audit.application.service.QueryAuditLogUseCase;
import cc.ivera.iam.audit.application.service.RecordSourcedAuditLogUseCase;
import cc.ivera.iam.audit.application.service.RecordAuditLogUseCase;
import cc.ivera.iam.audit.application.service.UpdateAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.application.service.VerifyAuditChainUseCase;
import cc.ivera.iam.audit.infrastructure.archive.AuditArchiveProperties;
import cc.ivera.iam.audit.infrastructure.archive.ParquetAuditArchiveWriterFactory;
import cc.ivera.iam.audit.infrastructure.archive.S3AuditArchiveUploader;
import cc.ivera.iam.audit.infrastructure.persistence.ConfigurableAuditAnalyticsAdapter;
import cc.ivera.iam.audit.infrastructure.persistence.JdbcAuditArchiveDataAdapter;
import cc.ivera.iam.audit.infrastructure.persistence.JdbcAuditChainAdapter;
import cc.ivera.iam.audit.infrastructure.persistence.JdbcAuditLogRepository;
import cc.ivera.iam.audit.infrastructure.persistence.JdbcAuditRetentionPolicyRepository;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditChainPersistenceMapper;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditRetentionPersistenceMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AuditArchiveProperties.class)
public class AuditConfiguration {

    @Bean
    public Clock auditClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator positiveIdGenerator(
            Clock auditClock,
            @Value("${iam.audit.node-id:1}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(auditClock, nodeId);
    }

    @Bean
    public AuditChainPort auditChainPort(AuditChainPersistenceMapper mapper) {
        return new JdbcAuditChainAdapter(mapper);
    }

    @Bean
    public AuditLogRepository auditLogRepository(
            AuditLogPersistenceMapper mapper,
            AuditChainPort auditChainPort) {
        return new JdbcAuditLogRepository(mapper, auditChainPort);
    }

    @Bean
    public RecordAuditLogUseCase recordAuditLogUseCase(
            AuditLogRepository auditLogRepository,
            PositiveIdGenerator idGenerator,
            Clock auditClock,
            AuditLogForwarder auditLogForwarder) {
        return new RecordAuditLogUseCase(auditLogRepository, idGenerator, auditClock, auditLogForwarder);
    }

    @Bean
    public QueryAuditLogUseCase queryAuditLogUseCase(AuditLogRepository auditLogRepository) {
        return new QueryAuditLogUseCase(auditLogRepository);
    }

    @Bean
    public RecordSourcedAuditLogUseCase recordSourcedAuditLogUseCase(
            AuditLogRepository auditLogRepository,
            PositiveIdGenerator idGenerator,
            AuditLogForwarder auditLogForwarder) {
        return new RecordSourcedAuditLogUseCase(auditLogRepository, idGenerator, auditLogForwarder);
    }

    @Bean
    public VerifyAuditChainUseCase verifyAuditChainUseCase(AuditChainPort auditChainPort) {
        return new VerifyAuditChainUseCase(auditChainPort);
    }

    @Bean
    public AuditRetentionPolicyRepository auditRetentionPolicyRepository(
            AuditRetentionPersistenceMapper mapper) {
        return new JdbcAuditRetentionPolicyRepository(mapper);
    }

    @Bean
    public GetAuditRetentionPolicyUseCase getAuditRetentionPolicyUseCase(
            AuditRetentionPolicyRepository auditRetentionPolicyRepository) {
        return new GetAuditRetentionPolicyUseCase(auditRetentionPolicyRepository);
    }

    @Bean
    public UpdateAuditRetentionPolicyUseCase updateAuditRetentionPolicyUseCase(
            AuditRetentionPolicyRepository auditRetentionPolicyRepository,
            Clock auditClock) {
        return new UpdateAuditRetentionPolicyUseCase(auditRetentionPolicyRepository, auditClock);
    }

    @Bean
    public PurgeExpiredAuditLogsUseCase purgeExpiredAuditLogsUseCase(
            AuditRetentionPolicyRepository auditRetentionPolicyRepository,
            Clock auditClock) {
        return new PurgeExpiredAuditLogsUseCase(auditRetentionPolicyRepository, auditClock);
    }

    @Bean
    public AuditAnalyticsPort auditAnalyticsPort(
            AuditLogPersistenceMapper mapper,
            @Value("${iam.audit.olap.engine:relational}") String olapEngine,
            Clock auditClock) {
        return new ConfigurableAuditAnalyticsAdapter(mapper, olapEngine, auditClock);
    }

    @Bean
    public AuditAnalyticsUseCase auditAnalyticsUseCase(AuditAnalyticsPort auditAnalyticsPort) {
        return new AuditAnalyticsUseCase(auditAnalyticsPort);
    }

    @Bean
    public AuditArchiveDataPort auditArchiveDataPort(AuditLogPersistenceMapper mapper) {
        return new JdbcAuditArchiveDataAdapter(mapper);
    }

    @Bean
    public AuditArchiveWriterFactory auditArchiveWriterFactory() {
        return new ParquetAuditArchiveWriterFactory();
    }

    @Bean
    public AuditArchiveUploader auditArchiveUploader(AuditArchiveProperties archiveProperties) {
        return new S3AuditArchiveUploader(archiveProperties);
    }

    @Bean
    public AuditArchiveExportUseCase auditArchiveExportUseCase(
            AuditArchiveDataPort auditArchiveDataPort,
            AuditArchiveWriterFactory auditArchiveWriterFactory,
            AuditArchiveUploader auditArchiveUploader,
            AuditArchiveProperties archiveProperties,
            Clock auditClock) {
        return new AuditArchiveExportUseCase(
                auditArchiveDataPort,
                auditArchiveWriterFactory,
                auditArchiveUploader,
                archiveProperties.isEnabled(),
                archiveProperties.getMaxRows(),
                archiveProperties.getPageSize(),
                archiveProperties.getKeyPrefix(),
                archiveProperties.getBucket(),
                auditClock);
    }
}
