package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.service.CreateMenuUseCase;
import cc.ivera.iam.identity.application.service.DeleteMenuUseCase;
import cc.ivera.iam.identity.application.service.DisableMenuUseCase;
import cc.ivera.iam.identity.application.service.EnableMenuUseCase;
import cc.ivera.iam.identity.application.service.GetMenuDetailUseCase;
import cc.ivera.iam.identity.application.service.ListMenusUseCase;
import cc.ivera.iam.identity.application.service.PublishMenuUseCase;
import cc.ivera.iam.identity.application.service.ReorderMenusUseCase;
import cc.ivera.iam.identity.application.service.UpdateMenuUseCase;
import cc.ivera.iam.identity.interfaces.http.MenuController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Menu catalogue use cases and the menu REST controller of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityMenuConfiguration {

    @Bean
    public CreateMenuUseCase createMenuUseCase(
            MenuRepository menuRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock) {
        return new CreateMenuUseCase(menuRepository, idGenerator, identityClock);
    }

    @Bean
    public UpdateMenuUseCase updateMenuUseCase(MenuRepository menuRepository) {
        return new UpdateMenuUseCase(menuRepository);
    }

    @Bean
    public EnableMenuUseCase enableMenuUseCase(MenuRepository menuRepository) {
        return new EnableMenuUseCase(menuRepository);
    }

    @Bean
    public DisableMenuUseCase disableMenuUseCase(MenuRepository menuRepository) {
        return new DisableMenuUseCase(menuRepository);
    }

    @Bean
    public PublishMenuUseCase publishMenuUseCase(MenuRepository menuRepository) {
        return new PublishMenuUseCase(menuRepository);
    }

    @Bean
    public DeleteMenuUseCase deleteMenuUseCase(MenuRepository menuRepository) {
        return new DeleteMenuUseCase(menuRepository);
    }

    @Bean
    public ListMenusUseCase listMenusUseCase(MenuRepository menuRepository) {
        return new ListMenusUseCase(menuRepository);
    }

    @Bean
    public GetMenuDetailUseCase getMenuDetailUseCase(MenuRepository menuRepository) {
        return new GetMenuDetailUseCase(menuRepository);
    }

    @Bean
    public ReorderMenusUseCase reorderMenusUseCase(MenuRepository menuRepository) {
        return new ReorderMenusUseCase(menuRepository);
    }

    @Bean
    public MenuController menuController(
            CreateMenuUseCase createMenuUseCase,
            UpdateMenuUseCase updateMenuUseCase,
            EnableMenuUseCase enableMenuUseCase,
            DisableMenuUseCase disableMenuUseCase,
            PublishMenuUseCase publishMenuUseCase,
            DeleteMenuUseCase deleteMenuUseCase,
            ListMenusUseCase listMenusUseCase,
            GetMenuDetailUseCase getMenuDetailUseCase,
            ReorderMenusUseCase reorderMenusUseCase) {
        return new MenuController(
                createMenuUseCase,
                updateMenuUseCase,
                enableMenuUseCase,
                disableMenuUseCase,
                publishMenuUseCase,
                deleteMenuUseCase,
                listMenusUseCase,
                getMenuDetailUseCase,
                reorderMenusUseCase);
    }
}
