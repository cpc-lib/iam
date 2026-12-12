package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.DisableUserUseCase;
import cc.ivera.iam.identity.application.service.EnableUserUseCase;
import cc.ivera.iam.identity.application.service.GetUserDetailUseCase;
import cc.ivera.iam.identity.application.service.KickUserSessionsUseCase;
import cc.ivera.iam.identity.application.service.ListUsersUseCase;
import cc.ivera.iam.identity.application.service.ResetUserPasswordUseCase;
import cc.ivera.iam.identity.application.service.UpdateUserUseCase;
import cc.ivera.iam.identity.interfaces.http.UserController;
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
    public CreateUserUseCase createUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock) {
        return new CreateUserUseCase(userRepository, tenantRepository, idGenerator, identityClock);
    }

    @Bean
    public UpdateUserUseCase updateUserUseCase(UserRepository userRepository) {
        return new UpdateUserUseCase(userRepository);
    }

    @Bean
    public EnableUserUseCase enableUserUseCase(UserRepository userRepository) {
        return new EnableUserUseCase(userRepository);
    }

    @Bean
    public DisableUserUseCase disableUserUseCase(
            UserRepository userRepository,
            UserSessionRevocationPort userSessionRevocationPort) {
        return new DisableUserUseCase(userRepository, userSessionRevocationPort);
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
            UserRepository userRepository) {
        return new UserController(
                createUserUseCase,
                updateUserUseCase,
                disableUserUseCase,
                enableUserUseCase,
                listUsersUseCase,
                getUserDetailUseCase,
                kickUserSessionsUseCase,
                resetUserPasswordUseCase,
                userRepository);
    }
}
