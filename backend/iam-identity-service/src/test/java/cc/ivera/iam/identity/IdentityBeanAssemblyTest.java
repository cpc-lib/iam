package cc.ivera.iam.identity;

import cc.ivera.iam.identity.application.service.DisableTenantUseCase;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.identity.application.service.QueryAssigneeDirectoryUseCase;
import cc.ivera.iam.identity.infrastructure.config.IdentityApprovalConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityDictConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityMenuConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityNavigationConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityPersistenceConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityRoleConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityTenantConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityUserConfiguration;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import cc.ivera.iam.identity.interfaces.http.InternalIdentityApprovalController;
import cc.ivera.iam.identity.interfaces.http.PermissionApprovalController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production identity bean wiring with {@code iam.identity.enabled=true}
 * so bean conflicts or missing dependencies are caught in unit tests rather than at container startup (DEF-013).
 */
class IdentityBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    IdentityPersistenceConfiguration.class,
                    IdentityUserConfiguration.class,
                    IdentityRoleConfiguration.class,
                    IdentityApprovalConfiguration.class,
                    IdentityMenuConfiguration.class,
                    IdentityNavigationConfiguration.class,
                    IdentityTenantConfiguration.class,
                    IdentityDictConfiguration.class)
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
