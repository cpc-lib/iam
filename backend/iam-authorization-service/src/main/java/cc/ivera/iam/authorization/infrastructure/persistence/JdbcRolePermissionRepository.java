package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

public final class JdbcRolePermissionRepository implements RolePermissionRepository {

    private final AuthorizationPolicyMapper mapper;
    private final TransactionTemplate transaction;
    private final PositiveIdGenerator idGenerator;

    public JdbcRolePermissionRepository(
            AuthorizationPolicyMapper mapper, PlatformTransactionManager transactionManager) {
        this(mapper, transactionManager, new TimeOrderedPositiveIdGenerator(Clock.systemUTC(), 4));
    }

    public JdbcRolePermissionRepository(
            AuthorizationPolicyMapper mapper,
            PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.transaction = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Override
    public void replacePermissions(long tenantId, long roleId, List<Long> permissionIds, long expectedRoleVersion) {
        transaction.executeWithoutResult(status -> {
            Instant now = Instant.now();
            mapper.revokeRolePermissions(tenantId, roleId, now);
            for (Long permissionId : new LinkedHashSet<>(permissionIds)) {
                long id = idGenerator.nextId();
                mapper.insertRolePermission(id, tenantId, roleId, permissionId, now);
            }
        });
    }

    @Override
    public List<Long> findActivePermissionIds(long tenantId, long roleId) {
        return mapper.selectActiveRolePermissionIds(tenantId, roleId);
    }

    @Override
    public List<CatalogEntry> findCatalog(long tenantId) {
        return mapper.selectPermissionCatalog(tenantId).stream()
                .map(JdbcRolePermissionRepository::toCatalogEntry)
                .toList();
    }

    @Override
    public List<CatalogEntry> findRolePermissions(long tenantId, long roleId) {
        return mapper.selectRolePermissionCatalog(tenantId, roleId).stream()
                .map(JdbcRolePermissionRepository::toCatalogEntry)
                .toList();
    }

    private static CatalogEntry toCatalogEntry(
            cc.ivera.iam.authorization.infrastructure.persistence.row.PermissionCatalogRow row) {
        return new CatalogEntry(
                row.permissionId(),
                row.resourceCode(),
                row.resourceName(),
                row.operationCode(),
                row.operationName());
    }
}
