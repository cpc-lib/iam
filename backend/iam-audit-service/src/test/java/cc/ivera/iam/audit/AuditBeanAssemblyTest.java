package cc.ivera.iam.audit;

import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.application.service.AuditAnalyticsUseCase;
import cc.ivera.iam.audit.application.service.GetAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.application.service.ListDeadLettersUseCase;
import cc.ivera.iam.audit.application.service.PurgeExpiredAuditLogsUseCase;
import cc.ivera.iam.audit.application.service.QueryAuditLogUseCase;
import cc.ivera.iam.audit.application.service.RecordAuditLogUseCase;
import cc.ivera.iam.audit.application.service.ReplayDeadLetterUseCase;
import cc.ivera.iam.audit.application.service.UpdateAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.application.service.VerifyAuditChainUseCase;
import cc.ivera.iam.audit.infrastructure.archive.AuditRetentionPurgeJob;
import cc.ivera.iam.audit.infrastructure.config.AuditConfiguration;
import cc.ivera.iam.audit.infrastructure.config.AuditLogForwardingConfiguration;
import cc.ivera.iam.audit.infrastructure.config.AuditRetentionPurgeConfiguration;
import cc.ivera.iam.audit.infrastructure.config.DeadLetterConfiguration;
import cc.ivera.iam.audit.infrastructure.forwarding.NoopAuditLogForwarder;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditChainPersistenceMapper;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditRetentionPersistenceMapper;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.DeadLetterPersistenceMapper;
import cc.ivera.iam.audit.interfaces.rest.AuditAnalyticsController;
import cc.ivera.iam.audit.interfaces.rest.AuditChainVerificationController;
import cc.ivera.iam.audit.interfaces.rest.AuditLogController;
import cc.ivera.iam.audit.interfaces.rest.AuditRetentionPolicyController;
import cc.ivera.iam.audit.interfaces.rest.DeadLetterController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link AuditConfiguration} bean wiring with {@code iam.audit.enabled=true} (DEF-013).
 */
class AuditBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    AuditConfiguration.class,
                    DeadLetterConfiguration.class,
                    AuditLogForwardingConfiguration.class,
                    AuditRetentionPurgeConfiguration.class,
                    ControllerScanConfiguration.class)
            .withBean(AuditLogPersistenceMapper.class, () -> Mockito.mock(AuditLogPersistenceMapper.class))
            .withBean(AuditChainPersistenceMapper.class, () -> Mockito.mock(AuditChainPersistenceMapper.class))
            .withBean(AuditRetentionPersistenceMapper.class, () -> Mockito.mock(AuditRetentionPersistenceMapper.class))
            .withBean(DeadLetterPersistenceMapper.class, () -> Mockito.mock(DeadLetterPersistenceMapper.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("iam.audit.enabled=true");

    @Test
    void wiresAllAuditUseCasesAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(RecordAuditLogUseCase.class);
            assertThat(ctx).hasSingleBean(QueryAuditLogUseCase.class);
            assertThat(ctx).hasSingleBean(AuditAnalyticsUseCase.class);
            assertThat(ctx).hasSingleBean(ListDeadLettersUseCase.class);
            assertThat(ctx).hasSingleBean(ReplayDeadLetterUseCase.class);
            assertThat(ctx).hasSingleBean(VerifyAuditChainUseCase.class);
            assertThat(ctx).hasSingleBean(GetAuditRetentionPolicyUseCase.class);
            assertThat(ctx).hasSingleBean(UpdateAuditRetentionPolicyUseCase.class);
            assertThat(ctx).hasSingleBean(PurgeExpiredAuditLogsUseCase.class);
            assertThat(ctx).hasSingleBean(AuditRetentionPurgeJob.class);
            assertThat(ctx).hasSingleBean(AuditLogForwarder.class);
            assertThat(ctx).getBean(AuditLogForwarder.class).isInstanceOf(NoopAuditLogForwarder.class);
            assertThat(ctx).hasSingleBean(AuditLogController.class);
            assertThat(ctx).hasSingleBean(AuditAnalyticsController.class);
            assertThat(ctx).hasSingleBean(DeadLetterController.class);
            assertThat(ctx).hasSingleBean(AuditChainVerificationController.class);
            assertThat(ctx).hasSingleBean(AuditRetentionPolicyController.class);
        });
    }

    /** 生产运行由 {@code @SpringBootApplication} 扫描 interfaces 包自动注册 Controller（DEF-028）。 */
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "cc.ivera.iam.audit.interfaces.rest")
    static class ControllerScanConfiguration {
    }
}
