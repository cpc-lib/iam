package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UiSchemaRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.service.GetFieldSchemaUseCase;
import cc.ivera.iam.identity.application.service.GetNavigationSchemaUseCase;
import cc.ivera.iam.identity.application.service.GetPageSchemaUseCase;
import cc.ivera.iam.identity.interfaces.http.NavigationController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Server-driven navigation and UI schema use cases of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityNavigationConfiguration {

    @Bean
    public GetNavigationSchemaUseCase getNavigationSchemaUseCase(
            MenuRepository menuRepository,
            UserRoleRepository userRoleRepository,
            RoleRepository roleRepository) {
        return new GetNavigationSchemaUseCase(menuRepository, userRoleRepository, roleRepository);
    }

    @Bean
    public GetPageSchemaUseCase getPageSchemaUseCase(UiSchemaRepository uiSchemaRepository) {
        return new GetPageSchemaUseCase(uiSchemaRepository);
    }

    @Bean
    public GetFieldSchemaUseCase getFieldSchemaUseCase(UiSchemaRepository uiSchemaRepository) {
        return new GetFieldSchemaUseCase(uiSchemaRepository);
    }

    @Bean
    public NavigationController navigationController(
            GetNavigationSchemaUseCase getNavigationSchemaUseCase,
            GetPageSchemaUseCase getPageSchemaUseCase,
            GetFieldSchemaUseCase getFieldSchemaUseCase) {
        return new NavigationController(getNavigationSchemaUseCase, getPageSchemaUseCase, getFieldSchemaUseCase);
    }
}
