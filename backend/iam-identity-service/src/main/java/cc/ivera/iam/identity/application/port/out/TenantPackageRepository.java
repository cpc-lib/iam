package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.TenantPackage;

import java.util.List;
import java.util.Optional;

public interface TenantPackageRepository {

    List<TenantPackage> findAll();

    Optional<TenantPackage> findById(long packageId);

    Optional<TenantPackage> findByCode(String packageCode);

    List<Long> findMenuIdsByPackageId(long packageId);

    long countBoundActiveTenants(long packageId);

    default List<Long> findBoundActiveTenantIds(long packageId) {
        return List.of();
    }

    TenantPackage save(TenantPackage tenantPackage);

    void update(TenantPackage tenantPackage, long expectedVersion);

    void replacePackageMenus(long packageId, List<Long> platformMenuIds);
}
