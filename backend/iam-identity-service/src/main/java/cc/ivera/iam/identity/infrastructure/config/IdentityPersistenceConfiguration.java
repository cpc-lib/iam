package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.DictDataRepository;
import cc.ivera.iam.identity.application.port.out.DictTypeRepository;
import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.application.port.out.OrganizationTargetValidationPort;
import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.ResourceShareExecutionPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.SodPolicyRepository;
import cc.ivera.iam.identity.application.port.out.TeamRoleAssignmentPort;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UiSchemaRepository;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.infrastructure.client.HttpApprovalWorkflowClientAdapter;
import cc.ivera.iam.identity.infrastructure.client.HttpAuthSessionRevocationAdapter;
import cc.ivera.iam.identity.infrastructure.client.HttpOrganizationTargetValidationAdapter;
import cc.ivera.iam.identity.infrastructure.client.HttpResourceShareExecutionAdapter;
import cc.ivera.iam.identity.infrastructure.client.HttpTeamRoleAssignmentAdapter;
import cc.ivera.iam.identity.infrastructure.client.HttpTenantPermissionProvisioningAdapter;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcDictDataRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcDictTypeRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcMenuRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcPermissionApprovalRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcRoleRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcSodPolicyRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcTenantRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcUiSchemaRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcUserDepartmentRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcUserRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcUserRoleRepository;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Identity persistence adapters (repositories) and outbound HTTP ports of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityPersistenceConfiguration {

    @Bean
    public Clock identityClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator positiveIdGenerator(
            Clock identityClock,
            @Value("${iam.identity.node-id:1}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(identityClock, nodeId);
    }

    @Bean
    public TenantRepository tenantRepository(IdentityPersistenceMapper mapper) {
        return new JdbcTenantRepository(mapper);
    }

    @Bean
    public UserRepository userRepository(
            IdentityPersistenceMapper mapper,
            PositiveIdGenerator positiveIdGenerator,
            UserSessionRevocationPort userSessionRevocationPort,
            @Value("${iam.platform.root-tenant-id}") long rootTenantId) {
        return new JdbcUserRepository(mapper, positiveIdGenerator, userSessionRevocationPort, rootTenantId);
    }

    @Bean
    public UserDepartmentRepository userDepartmentRepository(IdentityPersistenceMapper mapper) {
        return new JdbcUserDepartmentRepository(mapper);
    }

    @Bean
    public OrganizationTargetValidationPort organizationTargetValidationPort(
            @Value("${iam.organization.base-url:http://localhost:8083}") String organizationBaseUrl,
            @Value("${iam.identity.assignments.validate-targets-remotely:false}") boolean validateTargetsRemotely,
            ObjectMapper objectMapper) {
        if (!validateTargetsRemotely) {
            return OrganizationTargetValidationPort.noop();
        }
        return new HttpOrganizationTargetValidationAdapter(organizationBaseUrl, objectMapper);
    }

    @Bean
    public RoleRepository roleRepository(IdentityPersistenceMapper mapper, PositiveIdGenerator positiveIdGenerator) {
        return new JdbcRoleRepository(mapper, positiveIdGenerator);
    }

    @Bean
    public UserRoleRepository userRoleRepository(IdentityPersistenceMapper mapper) {
        return new JdbcUserRoleRepository(mapper);
    }

    @Bean
    public SodPolicyRepository sodPolicyRepository(IdentityPersistenceMapper mapper) {
        return new JdbcSodPolicyRepository(mapper);
    }

    @Bean
    public PermissionApprovalRepository permissionApprovalRepository(IdentityPersistenceMapper mapper) {
        return new JdbcPermissionApprovalRepository(mapper);
    }

    @Bean
    public MenuRepository menuRepository(IdentityPersistenceMapper mapper) {
        return new JdbcMenuRepository(mapper);
    }

    @Bean
    public UiSchemaRepository uiSchemaRepository(IdentityPersistenceMapper mapper, ObjectMapper objectMapper) {
        return new JdbcUiSchemaRepository(mapper, objectMapper);
    }

    @Bean
    public DictTypeRepository dictTypeRepository(IdentityPersistenceMapper mapper) {
        return new JdbcDictTypeRepository(mapper);
    }

    @Bean
    public DictDataRepository dictDataRepository(IdentityPersistenceMapper mapper) {
        return new JdbcDictDataRepository(mapper);
    }

    @Bean
    public UserSessionRevocationPort userSessionRevocationPort(
            @Value("${iam.auth.base-url:http://localhost:8081}") String authBaseUrl) {
        return new HttpAuthSessionRevocationAdapter(authBaseUrl);
    }

    @Bean
    public TeamRoleAssignmentPort teamRoleAssignmentPort(
            @Value("${iam.organization.base-url:http://localhost:8083}") String organizationBaseUrl) {
        return new HttpTeamRoleAssignmentAdapter(organizationBaseUrl);
    }

    @Bean
    public ResourceShareExecutionPort resourceShareExecutionPort(
            @Value("${iam.sharing.base-url:http://localhost:8085}") String sharingBaseUrl) {
        return new HttpResourceShareExecutionAdapter(sharingBaseUrl);
    }

    @Bean
    public TenantPermissionProvisioningPort tenantPermissionProvisioningPort(
            @Value("${iam.authorization.base-url:http://localhost:8084}") String authorizationBaseUrl) {
        return new HttpTenantPermissionProvisioningAdapter(authorizationBaseUrl);
    }

    @Bean
    public ApprovalWorkflowClientPort approvalWorkflowClientPort(
            @Value("${iam.workflow.base-url:http://localhost:8089}") String workflowBaseUrl,
            ObjectMapper objectMapper) {
        return new HttpApprovalWorkflowClientAdapter(workflowBaseUrl, objectMapper);
    }
}
