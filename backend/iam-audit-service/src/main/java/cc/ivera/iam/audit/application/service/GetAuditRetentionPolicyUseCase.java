package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditRetentionPolicyRepository;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicyNotFoundException;

import java.util.Objects;

public final class GetAuditRetentionPolicyUseCase {

    private final AuditRetentionPolicyRepository repository;

    public GetAuditRetentionPolicyUseCase(AuditRetentionPolicyRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public AuditRetentionPolicy get(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        return repository.findByTenant(tenantId)
                .orElseThrow(() -> new AuditRetentionPolicyNotFoundException(tenantId));
    }
}
