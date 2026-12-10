package com.enterprise.iam.identity;

import com.enterprise.iam.identity.application.service.DisableTenantUseCase;
import com.enterprise.iam.identity.application.service.PermissionApprovalUseCase;
import com.enterprise.iam.identity.application.service.QueryAssigneeDirectoryUseCase;
import com.enterprise.iam.identity.infrastructure.config.IdentityConfiguration;
import com.enterprise.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import com.enterprise.iam.identity.interfaces.http.InternalIdentityApprovalController;
import com.enterprise.iam.identity.interfaces.http.PermissionApprovalController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link IdentityConfiguration} bean wiring with {@code iam.identity.enabled=true}
 * so bean conflicts or missing dependencies are caught in unit tests rather than at container startup (DEF-013).
 */
class IdentityBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(IdentityConfiguration.class)
            .withBean(IdentityPersistenceMapper.class, () -> Mockito.mock(IdentityPersistenceMapper.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("iam.identity.enabled=true");

    @Test
    void wiresAllIdentityUseCasesAdaptersAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(PermissionApprovalUseCase.class);
            assertThat(ctx).hasSingleBean(QueryAssigneeDirectoryUseCase.class);
            assertThat(ctx).hasSingleBean(DisableTenantUseCase.class);
            assertThat(ctx).hasSingleBean(PermissionApprovalController.class);
            assertThat(ctx).hasSingleBean(InternalIdentityApprovalController.class);
        });
    }
}
