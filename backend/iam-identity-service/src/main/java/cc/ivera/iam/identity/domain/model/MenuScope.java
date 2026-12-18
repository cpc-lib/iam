package cc.ivera.iam.identity.domain.model;

/**
 * Scope classification for platform master menu catalog entries (SPEC 48 §16.3.1).
 */
public enum MenuScope {
    PLATFORM_ONLY,
    TENANT_ASSIGNABLE,
    COMMON;

    public boolean isAssignableToTenant() {
        return this == TENANT_ASSIGNABLE || this == COMMON;
    }
}
