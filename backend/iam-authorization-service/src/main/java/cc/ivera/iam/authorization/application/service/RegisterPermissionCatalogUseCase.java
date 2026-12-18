package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * DEF-176 ①: Declarative permission catalog self-registration use case allowing downstream
 * services to register new resource/operation permissions idempotently without modifying
 * hard-coded bootstrap lists or auto-granting them to any role (Fail-Closed).
 */
public class RegisterPermissionCatalogUseCase {

    private final TenantPermissionBootstrapRepository repository;

    public RegisterPermissionCatalogUseCase(TenantPermissionBootstrapRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public int register(long tenantId, Map<String, List<String>> resourceOperations) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (resourceOperations == null || resourceOperations.isEmpty()) {
            return 0;
        }
        return repository.registerCatalogEntries(tenantId, resourceOperations);
    }
}
