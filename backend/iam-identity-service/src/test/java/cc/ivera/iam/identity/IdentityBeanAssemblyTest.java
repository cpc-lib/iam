package cc.ivera.iam.identity;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.service.AssignTenantMenusUseCase;
import cc.ivera.iam.identity.application.service.BatchImportUsersUseCase;
import cc.ivera.iam.identity.application.service.DisableTenantUseCase;
import cc.ivera.iam.identity.application.service.ManagePlatformMenuCatalogUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantGovernanceConfigUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantOffboardingUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantPackageUseCase;
import cc.ivera.iam.identity.application.service.ManageUserAssignmentsUseCase;
import cc.ivera.iam.identity.application.service.ManageUserInvitationUseCase;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.identity.application.service.QueryAssigneeDirectoryUseCase;
import cc.ivera.iam.identity.application.service.SyncTenantPackageUseCase;
import cc.ivera.iam.identity.infrastructure.config.IdentityApprovalConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityDictConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityMenuConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityNavigationConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityPersistenceConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityRoleConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityTenantConfiguration;
import cc.ivera.iam.identity.infrastructure.config.IdentityUserConfiguration;
import cc.ivera.iam.identity.infrastructure.config.PlatformGovernanceConfiguration;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.infrastructure.outbox.IdentityApprovalOutboxConfiguration;
import cc.ivera.iam.identity.infrastructure.outbox.LoginProjectionOutboxConfiguration;
import cc.ivera.iam.outbox.OutboxEventHandler;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.interfaces.http.InternalIdentityApprovalController;
import cc.ivera.iam.identity.interfaces.http.PermissionApprovalController;
import cc.ivera.iam.identity.interfaces.http.PlatformAdminGuard;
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
                    IdentityDictConfiguration.class,
                    PlatformGovernanceConfiguration.class,
                    IdentityApprovalOutboxConfiguration.class,
                    LoginProjectionOutboxConfiguration.class)
            .withBean(IdentityPersistenceMapper.class, () -> Mockito.mock(IdentityPersistenceMapper.class))
            .withBean(PlatformGovernanceMapper.class, () -> Mockito.mock(PlatformGovernanceMapper.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(AuditEventRecorder.class, () -> Mockito.mock(AuditEventRecorder.class))
            .withPropertyValues(
                    "iam.identity.enabled=true",
                    "iam.platform.root-tenant-id=10001");

    @Test
    void wiresAllIdentityUseCasesAdaptersAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(PermissionApprovalUseCase.class);
            assertThat(ctx).hasSingleBean(ManageUserAssignmentsUseCase.class);
            assertThat(ctx).hasSingleBean(QueryAssigneeDirectoryUseCase.class);
            assertThat(ctx).hasSingleBean(DisableTenantUseCase.class);
            assertThat(ctx).hasSingleBean(ManagePlatformMenuCatalogUseCase.class);
            assertThat(ctx).hasSingleBean(ManageTenantPackageUseCase.class);
            assertThat(ctx).hasSingleBean(AssignTenantMenusUseCase.class);
            assertThat(ctx).hasSingleBean(SyncTenantPackageUseCase.class);
            assertThat(ctx).hasSingleBean(ManageTenantGovernanceConfigUseCase.class);
            assertThat(ctx).hasSingleBean(ManageTenantOffboardingUseCase.class);
            assertThat(ctx).hasSingleBean(ManageUserInvitationUseCase.class);
            assertThat(ctx).hasSingleBean(BatchImportUsersUseCase.class);
            assertThat(ctx).hasSingleBean(PlatformAdminGuard.class);
            assertThat(ctx).hasSingleBean(PermissionApprovalController.class);
            assertThat(ctx).hasSingleBean(InternalIdentityApprovalController.class);
            assertThat(ctx).hasSingleBean(ApprovalWorkflowOutboxPort.class);
            assertThat(ctx).hasSingleBean(LoginProjectionOutboxPort.class);
            assertThat(ctx.getBeansOfType(OutboxEventHandler.class)).hasSize(3);
        });
    }
}
