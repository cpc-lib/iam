package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.ResourceShareExecutionPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.SodPolicyRepository;
import cc.ivera.iam.identity.application.port.out.TeamRoleAssignmentPort;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.identity.application.service.QueryAssigneeDirectoryUseCase;
import cc.ivera.iam.identity.application.service.SodPolicyUseCase;
import cc.ivera.iam.identity.interfaces.http.InternalIdentityApprovalController;
import cc.ivera.iam.identity.interfaces.http.PermissionApprovalController;
import cc.ivera.iam.identity.interfaces.http.SodPolicyController;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Separation-of-duties policy and permission approval use cases of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityApprovalConfiguration {

    @Bean
    public SodPolicyUseCase sodPolicyUseCase(
            SodPolicyRepository sodPolicyRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock) {
        return new SodPolicyUseCase(sodPolicyRepository, idGenerator, identityClock);
    }

    @Bean
    public SodPolicyController sodPolicyController(SodPolicyUseCase sodPolicyUseCase) {
        return new SodPolicyController(sodPolicyUseCase);
    }

    @Bean
    public QueryAssigneeDirectoryUseCase queryAssigneeDirectoryUseCase(
            UserRepository userRepository,
            UserDepartmentRepository userDepartmentRepository,
            Clock identityClock) {
        return new QueryAssigneeDirectoryUseCase(userRepository, userDepartmentRepository, identityClock);
    }

    @Bean
    public PermissionApprovalUseCase permissionApprovalUseCase(
            PermissionApprovalRepository permissionApprovalRepository,
            UserRoleRepository userRoleRepository,
            SodPolicyUseCase sodPolicyUseCase,
            PositiveIdGenerator idGenerator,
            Clock identityClock,
            TeamRoleAssignmentPort teamRoleAssignmentPort,
            ResourceShareExecutionPort resourceShareExecutionPort,
            ObjectProvider<ApprovalWorkflowOutboxPort> approvalWorkflowOutboxPort,
            UserRepository userRepository,
            UserDepartmentRepository userDepartmentRepository,
            RoleRepository roleRepository,
            @Value("${iam.workflow.strict-required:true}") boolean strictWorkflowRequired) {
        return new PermissionApprovalUseCase(
                permissionApprovalRepository,
                userRoleRepository,
                sodPolicyUseCase,
                idGenerator,
                identityClock,
                teamRoleAssignmentPort,
                resourceShareExecutionPort,
                approvalWorkflowOutboxPort.getIfAvailable(),
                userRepository,
                userDepartmentRepository,
                roleRepository,
                strictWorkflowRequired);
    }

    @Bean
    public PermissionApprovalController permissionApprovalController(
            PermissionApprovalUseCase permissionApprovalUseCase) {
        return new PermissionApprovalController(permissionApprovalUseCase);
    }

    @Bean
    public InternalIdentityApprovalController internalIdentityApprovalController(
            QueryAssigneeDirectoryUseCase queryAssigneeDirectoryUseCase,
            PermissionApprovalUseCase permissionApprovalUseCase) {
        return new InternalIdentityApprovalController(queryAssigneeDirectoryUseCase, permissionApprovalUseCase);
    }
}
