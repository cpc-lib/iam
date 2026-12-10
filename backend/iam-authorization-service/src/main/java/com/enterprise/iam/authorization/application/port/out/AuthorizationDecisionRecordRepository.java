package com.enterprise.iam.authorization.application.port.out;

import com.enterprise.iam.authorization.domain.model.AuthorizationResult;

import java.util.Optional;

public interface AuthorizationDecisionRecordRepository {

    Optional<AuthorizationResult> findById(long decisionId);

    default Optional<AuthorizationResult> findByTenantAndId(long tenantId, long decisionId) {
        return findById(decisionId);
    }

    void record(AuthorizationResult result);

    default void record(long tenantId, AuthorizationResult result) {
        record(result);
    }
}
