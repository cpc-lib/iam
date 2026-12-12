package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.domain.model.Tenant;

import java.util.List;
import java.util.Objects;

public class ListTenantsUseCase {

    private final TenantRepository tenantRepository;

    public ListTenantsUseCase(TenantRepository tenantRepository) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
    }

    public List<Tenant> listTenants(String keyword, String status) {
        return tenantRepository.findAll(keyword, status);
    }
}
