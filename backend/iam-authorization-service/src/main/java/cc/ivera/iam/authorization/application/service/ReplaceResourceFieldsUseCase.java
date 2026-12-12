package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository;
import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository.ResourceFieldInput;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Objects;

public class ReplaceResourceFieldsUseCase {

    private final ResourceFieldRepository resourceFieldRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;

    public ReplaceResourceFieldsUseCase(ResourceFieldRepository resourceFieldRepository) {
        this(resourceFieldRepository, null, null);
    }

    public ReplaceResourceFieldsUseCase(
            ResourceFieldRepository resourceFieldRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache) {
        this.resourceFieldRepository = Objects.requireNonNull(resourceFieldRepository);
        this.permissionVersionRepository = permissionVersionRepository;
        this.planCache = planCache;
    }

    @Transactional(rollbackFor = Exception.class)
    public Result replace(long tenantId, long resourceId, List<ResourceFieldInput> fields, long expectedResourceVersion) {
        Objects.requireNonNull(fields, "fields must not be null");
        resourceFieldRepository.replaceFields(tenantId, resourceId, fields, expectedResourceVersion);
        if (permissionVersionRepository != null) {
            permissionVersionRepository.incrementTenantPermissionVersion(tenantId, "RESOURCE_FIELDS_REPLACED");
        }
        if (planCache != null) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        planCache.evictTenant(tenantId);
                    }
                });
            } else {
                planCache.evictTenant(tenantId);
            }
        }
        return new Result(resourceId, expectedResourceVersion + 1, "ACTIVE");
    }

    public record Result(long id, long version, String status) {
    }
}
