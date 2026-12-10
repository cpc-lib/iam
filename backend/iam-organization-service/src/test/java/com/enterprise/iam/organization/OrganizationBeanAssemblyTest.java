package com.enterprise.iam.organization;

import com.enterprise.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import com.enterprise.iam.organization.application.service.AssignTeamRoleUseCase;
import com.enterprise.iam.organization.application.service.CreateOrganizationUseCase;
import com.enterprise.iam.organization.application.service.GetOrganizationLeaderChainUseCase;
import com.enterprise.iam.organization.infrastructure.config.OrganizationConfiguration;
import com.enterprise.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper;
import com.enterprise.iam.organization.interfaces.rest.InternalOrganizationController;
import com.enterprise.iam.organization.interfaces.rest.OrganizationController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link OrganizationConfiguration} bean wiring with {@code iam.organization.enabled=true} (DEF-013).
 */
class OrganizationBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(OrganizationConfiguration.class)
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
