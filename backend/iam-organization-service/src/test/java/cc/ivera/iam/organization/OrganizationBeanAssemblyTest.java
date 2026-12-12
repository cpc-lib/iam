package cc.ivera.iam.organization;

import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.service.AssignTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateOrganizationUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationLeaderChainUseCase;
import cc.ivera.iam.organization.infrastructure.config.OrganizationControllerConfiguration;
import cc.ivera.iam.organization.infrastructure.config.OrganizationCoreConfiguration;
import cc.ivera.iam.organization.infrastructure.config.OrganizationRepositoryConfiguration;
import cc.ivera.iam.organization.infrastructure.config.OrganizationTeamUseCaseConfiguration;
import cc.ivera.iam.organization.infrastructure.config.OrganizationUseCaseConfiguration;
import cc.ivera.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper;
import cc.ivera.iam.organization.interfaces.rest.InternalOrganizationController;
import cc.ivera.iam.organization.interfaces.rest.OrganizationController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production organization configuration bean wiring with {@code iam.organization.enabled=true} (DEF-013).
 */
class OrganizationBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    OrganizationCoreConfiguration.class,
                    OrganizationRepositoryConfiguration.class,
                    OrganizationUseCaseConfiguration.class,
                    OrganizationTeamUseCaseConfiguration.class,
                    OrganizationControllerConfiguration.class)
            .withBean(OrganizationPersistenceMapper.class, () -> Mockito.mock(OrganizationPersistenceMapper.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("iam.organization.enabled=true");

    @Test
    void wiresAllOrganizationUseCasesAdaptersAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(DepartmentMemberDirectoryPort.class);
            assertThat(ctx).hasSingleBean(CreateOrganizationUseCase.class);
            assertThat(ctx).hasSingleBean(GetOrganizationLeaderChainUseCase.class);
            assertThat(ctx).hasSingleBean(AssignTeamRoleUseCase.class);
            assertThat(ctx).hasSingleBean(OrganizationController.class);
            assertThat(ctx).hasSingleBean(InternalOrganizationController.class);
        });
    }
}
