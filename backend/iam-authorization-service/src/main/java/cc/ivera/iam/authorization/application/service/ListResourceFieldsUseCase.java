package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository;
import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository.ResourceFieldSummary;

import java.util.List;
import java.util.Objects;

/** Read-only listing of a resource's declared fields for the administration console (DEF-178). */
public class ListResourceFieldsUseCase {

    private final ResourceFieldRepository resourceFieldRepository;

    public ListResourceFieldsUseCase(ResourceFieldRepository resourceFieldRepository) {
        this.resourceFieldRepository = Objects.requireNonNull(resourceFieldRepository);
    }

    public List<ResourceFieldSummary> list(long tenantId, long resourceId) {
        if (tenantId <= 0 || resourceId <= 0) {
            throw new IllegalArgumentException("tenantId and resourceId must be positive");
        }
        return resourceFieldRepository.listByTenantAndResource(tenantId, resourceId);
    }
}
