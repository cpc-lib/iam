package com.enterprise.iam.authorization.infrastructure.persistence;

import com.enterprise.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import com.enterprise.iam.authorization.domain.model.AuthorizationResult;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryAuthorizationDecisionRecordRepository
        implements AuthorizationDecisionRecordRepository {

    private record StoredDecision(long tenantId, AuthorizationResult result) {
    }

    private final ConcurrentHashMap<Long, StoredDecision> store = new ConcurrentHashMap<>();

    @Override
    public Optional<AuthorizationResult> findById(long decisionId) {
        StoredDecision stored = store.get(decisionId);
        return stored == null ? Optional.empty() : Optional.of(stored.result());
    }

    @Override
    public Optional<AuthorizationResult> findByTenantAndId(long tenantId, long decisionId) {
        if (tenantId <= 0) {
            return Optional.empty();
        }
        StoredDecision stored = store.get(decisionId);
        if (stored == null || stored.tenantId() != tenantId) {
            return Optional.empty();
        }
        return Optional.of(stored.result());
    }

    @Override
    public void record(AuthorizationResult result) {
        record(0L, result);
    }

    @Override
    public void record(long tenantId, AuthorizationResult result) {
        store.put(result.decisionId(), new StoredDecision(tenantId, result));
    }
}
