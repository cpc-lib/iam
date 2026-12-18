package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.PlatformMenu;

import java.util.List;
import java.util.Optional;

public interface PlatformMenuRepository {

    List<PlatformMenu> findAll(MenuScope scope, String status);

    Optional<PlatformMenu> findById(long id);

    Optional<PlatformMenu> findByMenuKey(String menuKey);

    PlatformMenu save(PlatformMenu menu);

    void update(PlatformMenu menu, long expectedVersion);
}
