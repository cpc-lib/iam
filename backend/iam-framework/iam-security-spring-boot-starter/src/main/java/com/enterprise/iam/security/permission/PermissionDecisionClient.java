package com.enterprise.iam.security.permission;

/**
 * Outbound port to the PDP code-based decision endpoint. Implementations must
 * treat transport failures as {@link Decision#UNAVAILABLE} rather than ALLOW.
 */
public interface PermissionDecisionClient {

    Decision decide(PermissionCheckCommand command);

    enum Decision {
        ALLOW,
        DENY,
        UNAVAILABLE
    }
}
