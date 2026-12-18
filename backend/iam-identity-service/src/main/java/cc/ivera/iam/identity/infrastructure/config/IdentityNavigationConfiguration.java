package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.application.port.out.PageOperationAuthorizationPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.UiSchemaRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.service.GetFieldSchemaUseCase;
import cc.ivera.iam.identity.application.service.GetNavigationSchemaUseCase;
import cc.ivera.iam.identity.application.service.GetPageSchemaUseCase;
import cc.ivera.iam.identity.infrastructure.client.PdpPageOperationAuthorizationAdapter;
import cc.ivera.iam.identity.interfaces.http.NavigationController;
import cc.ivera.iam.security.permission.PermissionDecisionClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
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
            RoleRepository roleRepository,
            ObjectProvider<TenantMenuEntitlementRepository> entitlementRepositoryProvider,
            @Value("${iam.platform.root-tenant-id:0}") long rootTenantId) {
        return new GetNavigationSchemaUseCase(
                menuRepository,
                userRoleRepository,
                roleRepository,
                entitlementRepositoryProvider.getIfAvailable(),
                rootTenantId);
    }

    @Bean
    public GetPageSchemaUseCase getPageSchemaUseCase(
            UiSchemaRepository uiSchemaRepository,
            ObjectProvider<PermissionDecisionClient> permissionDecisionClientProvider,
            @Value("${iam.security.authorization.enabled:false}") boolean authorizationEnabled) {
        PermissionDecisionClient decisionClient = permissionDecisionClientProvider.getIfAvailable();
        PageOperationAuthorizationPort authPort = (authorizationEnabled && decisionClient != null)
                ? new PdpPageOperationAuthorizationAdapter(decisionClient)
                : null;
        return new GetPageSchemaUseCase(uiSchemaRepository, authPort);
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
