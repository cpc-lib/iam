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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link AuditConfiguration} bean wiring with {@code iam.audit.enabled=true} (DEF-013).
 */
class AuditBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AuditConfiguration.class)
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
}
