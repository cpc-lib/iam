package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.domain.model.TenantPackage;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantPackageRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcTenantPackageRepository implements TenantPackageRepository {

    private final PlatformGovernanceMapper mapper;
    private final PositiveIdGenerator idGenerator;

    public JdbcTenantPackageRepository(
            PlatformGovernanceMapper mapper,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Override
    public List<TenantPackage> findAll() {
        return mapper.selectAllTenantPackages().stream()
                .map(JdbcTenantPackageRepository::toDomain)
                .toList();
    }

    @Override
    public Optional<TenantPackage> findById(long packageId) {
        return Optional.ofNullable(mapper.selectTenantPackageById(packageId))
                .map(JdbcTenantPackageRepository::toDomain);
    }

    @Override
    public Optional<TenantPackage> findByCode(String packageCode) {
        return Optional.ofNullable(mapper.selectTenantPackageByCode(packageCode))
                .map(JdbcTenantPackageRepository::toDomain);
    }

    @Override
    public List<Long> findMenuIdsByPackageId(long packageId) {
        List<Long> ids = mapper.selectPackageMenuIds(packageId);
        return ids == null ? List.of() : ids;
    }

    @Override
    public long countBoundActiveTenants(long packageId) {
        return mapper.countBoundActiveTenantsByPackageId(packageId);
    }

    @Override
    public List<Long> findBoundActiveTenantIds(long packageId) {
        List<Long> ids = mapper.selectBoundActiveTenantIdsByPackageId(packageId);
        return ids == null ? List.of() : ids;
    }

    @Override
    public TenantPackage save(TenantPackage pkg) {
        Instant now = pkg.createdAt() == null ? Instant.now() : pkg.createdAt();
        int inserted = mapper.insertTenantPackage(
                pkg.id(),
                pkg.packageCode(),
                pkg.packageName(),
                pkg.description(),
                pkg.defaultMaxUsers(),
                pkg.defaultMaxStorageBytes(),
                pkg.status(),
                now);
        if (inserted != 1) {
            throw new IllegalStateException("tenant package insert did not affect exactly one row");
        }
        return pkg;
    }

    @Override
    public void update(TenantPackage pkg, long expectedVersion) {
        int updated = mapper.updateTenantPackage(
                pkg.id(),
                pkg.packageName(),
                pkg.description(),
                pkg.defaultMaxUsers(),
                pkg.defaultMaxStorageBytes(),
                pkg.status(),
                expectedVersion,
                pkg.updatedAt() == null ? Instant.now() : pkg.updatedAt());
        if (updated != 1) {
            throw new IllegalStateException("tenant package update conflict");
        }
    }

    @Override
    public void replacePackageMenus(long packageId, List<Long> platformMenuIds) {
        mapper.deletePackageMenusByPackageId(packageId);
        if (platformMenuIds == null || platformMenuIds.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        for (Long menuId : platformMenuIds) {
            mapper.insertPackageMenu(idGenerator.nextId(), packageId, menuId, now);
        }
    }

    private static TenantPackage toDomain(TenantPackageRow row) {
        return new TenantPackage(
                row.id(),
                row.packageCode(),
                row.packageName(),
                row.description(),
                row.defaultMaxUsers(),
                row.defaultMaxStorageBytes(),
                row.status(),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
