package com.enterprise.iam.authorization.infrastructure.persistence;

import com.enterprise.iam.authorization.application.port.out.PermissionCodeRepository;
import com.enterprise.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;

import java.util.Objects;
import java.util.Optional;

public final class JdbcPermissionCodeRepository implements PermissionCodeRepository {

    private final AuthorizationPolicyMapper mapper;

    public JdbcPermissionCodeRepository(AuthorizationPolicyMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<Long> findActiveResourceId(long tenantId, String resourceCode) {
        if (resourceCode == null || resourceCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectActiveResourceIdByCode(tenantId, resourceCode.trim()));
    }

    @Override
    public Optional<Long> findActiveOperationId(long tenantId, String operationCode) {
        if (operationCode == null || operationCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectActiveOperationIdByCode(tenantId, operationCode.trim()));
    }
}
