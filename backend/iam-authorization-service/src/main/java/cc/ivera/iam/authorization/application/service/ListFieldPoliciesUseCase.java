package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository.FieldPolicySummary;

import java.util.List;
import java.util.Objects;

/** Read-only tenant listing of field policies for the administration console (DEF-178). */
public class ListFieldPoliciesUseCase {

    private final FieldPolicyRepository fieldPolicyRepository;

    public ListFieldPoliciesUseCase(FieldPolicyRepository fieldPolicyRepository) {
        this.fieldPolicyRepository = Objects.requireNonNull(fieldPolicyRepository);
    }

    public List<FieldPolicySummary> list(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        return fieldPolicyRepository.listByTenant(tenantId);
    }
}
