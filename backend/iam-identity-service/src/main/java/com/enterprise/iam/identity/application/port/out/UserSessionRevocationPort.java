package com.enterprise.iam.identity.application.port.out;

public interface UserSessionRevocationPort {

    void kickUserSessions(long tenantId, long userId);

    default void revokeTenantSessions(long tenantId) {
        // default no-op for unit-test stubs
    }

    default void resetPasswordCredential(long tenantId, long userId, String passwordPhc) {
        // default no-op for unit-test stubs
    }
}
