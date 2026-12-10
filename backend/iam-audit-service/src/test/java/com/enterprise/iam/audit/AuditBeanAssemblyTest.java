package com.enterprise.iam.audit;

import com.enterprise.iam.audit.application.service.AuditAnalyticsUseCase;
import com.enterprise.iam.audit.application.service.QueryAuditLogUseCase;
import com.enterprise.iam.audit.application.service.RecordAuditLogUseCase;
import com.enterprise.iam.audit.infrastructure.config.AuditConfiguration;
import com.enterprise.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;
import com.enterprise.iam.audit.interfaces.rest.AuditAnalyticsController;
import com.enterprise.iam.audit.interfaces.rest.AuditLogController;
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
            .withUserConfiguration(AuditConfiguration.class, ControllerScanConfiguration.class)
            .withBean(AuditLogPersistenceMapper.class, () -> Mockito.mock(AuditLogPersistenceMapper.class))
            .withPropertyValues("iam.audit.enabled=true");

    @Test
    void wiresAllAuditUseCasesAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(RecordAuditLogUseCase.class);
            assertThat(ctx).hasSingleBean(QueryAuditLogUseCase.class);
            assertThat(ctx).hasSingleBean(AuditAnalyticsUseCase.class);
            assertThat(ctx).hasSingleBean(AuditLogController.class);
            assertThat(ctx).hasSingleBean(AuditAnalyticsController.class);
        });
    }

    /** 生产运行由 {@code @SpringBootApplication} 扫描 interfaces 包自动注册 Controller（DEF-028）。 */
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "com.enterprise.iam.audit.interfaces.rest")
    static class ControllerScanConfiguration {
    }
}
