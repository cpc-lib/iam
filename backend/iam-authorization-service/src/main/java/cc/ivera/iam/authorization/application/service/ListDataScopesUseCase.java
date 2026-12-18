package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.DataScopeRepository.DataScopeSummary;

import java.util.List;
import java.util.Objects;

/** Read-only tenant listing of data scopes for the administration console (DEF-178). */
public class ListDataScopesUseCase {

    private final DataScopeRepository dataScopeRepository;

    public ListDataScopesUseCase(DataScopeRepository dataScopeRepository) {
        this.dataScopeRepository = Objects.requireNonNull(dataScopeRepository);
    }

    public List<DataScopeSummary> list(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        return dataScopeRepository.listByTenant(tenantId);
    }
}
