package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.OrganizationTargetValidationPort;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.BatchImportUsersUseCase;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.DisableUserUseCase;
import cc.ivera.iam.identity.application.service.EnableUserUseCase;
import cc.ivera.iam.identity.application.service.GetUserDetailUseCase;
import cc.ivera.iam.identity.application.service.KickUserSessionsUseCase;
import cc.ivera.iam.identity.application.service.ListUsersUseCase;
import cc.ivera.iam.identity.application.service.ManageGlobalMembershipUseCase;
import cc.ivera.iam.identity.application.service.ManageUserAssignmentsUseCase;
import cc.ivera.iam.identity.application.service.ManageUserInvitationUseCase;
import cc.ivera.iam.identity.application.service.ResetUserPasswordUseCase;
import cc.ivera.iam.identity.application.service.UpdateUserUseCase;
import cc.ivera.iam.identity.interfaces.http.UserController;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * User lifecycle use cases and the user REST controller of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityUserConfiguration {

    @Bean
    public ManageUserAssignmentsUseCase manageUserAssignmentsUseCase(
            UserRepository userRepository,
            UserDepartmentRepository userDepartmentRepository,
            OrganizationTargetValidationPort organizationTargetValidationPort,
            PositiveIdGenerator idGenerator,
            Clock identityClock,
            AuditEventRecorder auditEventRecorder) {
        return new ManageUserAssignmentsUseCase(
                userRepository,
                userDepartmentRepository,
                organizationTargetValidationPort,
                idGenerator,
                identityClock,
                auditEventRecorder);
    }

    @Bean
    public CreateUserUseCase createUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            ManageUserAssignmentsUseCase manageUserAssignmentsUseCase,
            ObjectProvider<TenantGovernanceConfigRepository> tenantGovernanceConfigRepositoryProvider) {
        return new CreateUserUseCase(
                userRepository, tenantRepository, idGenerator, identityClock,
                auditEventRecorder, loginProjectionOutboxPort, manageUserAssignmentsUseCase,
                tenantGovernanceConfigRepositoryProvider.getIfAvailable());
    }

    @Bean
    public BatchImportUsersUseCase batchImportUsersUseCase(CreateUserUseCase createUserUseCase) {
        return new BatchImportUsersUseCase(createUserUseCase);
    }

    @Bean
    public UpdateUserUseCase updateUserUseCase(
            UserRepository userRepository,
            ManageUserAssignmentsUseCase manageUserAssignmentsUseCase,
            Clock identityClock) {
        return new UpdateUserUseCase(userRepository, manageUserAssignmentsUseCase, identityClock);
    }

    @Bean
    public EnableUserUseCase enableUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock identityClock) {
        return new EnableUserUseCase(
                userRepository, tenantRepository, auditEventRecorder,
                loginProjectionOutboxPort, identityClock);
    }

    @Bean
    public DisableUserUseCase disableUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            UserSessionRevocationPort userSessionRevocationPort,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock identityClock,
            ObjectProvider<UserRoleRepository> userRoleRepositoryProvider,
            ObjectProvider<UserDepartmentRepository> userDepartmentRepositoryProvider,
            ObjectProvider<TenantPermissionProvisioningPort> permissionProvisioningPortProvider,
            ObjectProvider<ManageGlobalMembershipUseCase> globalMembershipUseCaseProvider) {
        return new DisableUserUseCase(
                userRepository, tenantRepository, userSessionRevocationPort,
                auditEventRecorder, loginProjectionOutboxPort, identityClock,
                userRoleRepositoryProvider.getIfAvailable(),
                userDepartmentRepositoryProvider.getIfAvailable(),
                permissionProvisioningPortProvider.getIfAvailable(),
                globalMembershipUseCaseProvider.getIfAvailable());
    }

    @Bean
    public ListUsersUseCase listUsersUseCase(UserRepository userRepository) {
        return new ListUsersUseCase(userRepository);
    }

    @Bean
    public GetUserDetailUseCase getUserDetailUseCase(UserRepository userRepository) {
        return new GetUserDetailUseCase(userRepository);
    }

    @Bean
    public KickUserSessionsUseCase kickUserSessionsUseCase(
            UserRepository userRepository,
            UserSessionRevocationPort userSessionRevocationPort) {
        return new KickUserSessionsUseCase(userRepository, userSessionRevocationPort);
    }

    @Bean
    public ResetUserPasswordUseCase resetUserPasswordUseCase(
            UserRepository userRepository,
            UserSessionRevocationPort userSessionRevocationPort) {
        return new ResetUserPasswordUseCase(userRepository, userSessionRevocationPort);
    }

    @Bean
    public UserController userController(
            CreateUserUseCase createUserUseCase,
            UpdateUserUseCase updateUserUseCase,
            DisableUserUseCase disableUserUseCase,
            EnableUserUseCase enableUserUseCase,
            ListUsersUseCase listUsersUseCase,
            GetUserDetailUseCase getUserDetailUseCase,
            KickUserSessionsUseCase kickUserSessionsUseCase,
            ResetUserPasswordUseCase resetUserPasswordUseCase,
            UserRepository userRepository,
            ManageUserAssignmentsUseCase manageUserAssignmentsUseCase,
            BatchImportUsersUseCase batchImportUsersUseCase,
            ObjectProvider<ManageUserInvitationUseCase> manageUserInvitationUseCaseProvider) {
        return new UserController(
                createUserUseCase,
                updateUserUseCase,
                disableUserUseCase,
                enableUserUseCase,
                listUsersUseCase,
                getUserDetailUseCase,
                kickUserSessionsUseCase,
                resetUserPasswordUseCase,
                userRepository,
                manageUserAssignmentsUseCase,
                batchImportUsersUseCase,
                manageUserInvitationUseCaseProvider.getIfAvailable());
    }
}
