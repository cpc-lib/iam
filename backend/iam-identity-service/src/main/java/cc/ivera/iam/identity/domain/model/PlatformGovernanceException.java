package cc.ivera.iam.identity.domain.model;

import java.util.Objects;

/**
 * Typed domain exception for SPEC 48 platform governance & menu entitlement violations.
 */
public final class PlatformGovernanceException extends RuntimeException {

    private final String errorCode;
    private final int httpStatus;

    public PlatformGovernanceException(String errorCode, int httpStatus, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.httpStatus = httpStatus;
    }

    public String errorCode() {
        return errorCode;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public static PlatformGovernanceException platformAdminRequired(String message) {
        return new PlatformGovernanceException("IAM_PLATFORM_ADMIN_REQUIRED", 403, message);
    }

    public static PlatformGovernanceException rootTenantProtected(String message) {
        return new PlatformGovernanceException("IAM_ROOT_TENANT_PROTECTED", 403, message);
    }

    public static PlatformGovernanceException platformOnlyMenuForbidden(String menuKey) {
        return new PlatformGovernanceException(
                "IAM_PLATFORM_ONLY_MENU_FORBIDDEN",
                403,
                "Platform-only menu cannot be assigned to an ordinary tenant or package: " + menuKey);
    }

    public static PlatformGovernanceException tenantMenuExceedsEntitlement(String message) {
        return new PlatformGovernanceException("IAM_TENANT_MENU_EXCEEDS_ENTITLEMENT", 403, message);
    }

    public static PlatformGovernanceException entitlementVersionConflict(long expected, long actual) {
        return new PlatformGovernanceException(
                "IAM_TENANT_ENTITLEMENT_VERSION_CONFLICT",
                409,
                "Tenant entitlement version conflict: expected " + expected + ", actual " + actual);
    }

    public static PlatformGovernanceException packageInUse(long packageId, long activeTenants) {
        return new PlatformGovernanceException(
                "IAM_TENANT_PACKAGE_IN_USE",
                409,
                "Tenant package " + packageId + " is currently bound to " + activeTenants + " active tenant(s)");
    }

    public static PlatformGovernanceException packageDisabled(long packageId) {
        return new PlatformGovernanceException(
                "IAM_TENANT_PACKAGE_DISABLED",
                409,
                "Tenant package " + packageId + " is disabled");
    }

    public static PlatformGovernanceException packageNotFound(long packageId) {
        return new PlatformGovernanceException(
                "IAM_TENANT_PACKAGE_NOT_FOUND",
                404,
                "Tenant package not found: " + packageId);
    }

    public static PlatformGovernanceException tenantNotFound(long tenantId) {
        return new PlatformGovernanceException(
                "IAM_TENANT_NOT_FOUND",
                404,
                "Tenant not found: " + tenantId);
    }

    public static PlatformGovernanceException tenantQuotaExceeded(String resource, long currentCount, long limit) {
        return new PlatformGovernanceException(
                "IAM_TENANT_QUOTA_EXCEEDED",
                403,
                "Tenant quota exceeded for " + resource + ": current=" + currentCount + ", limit=" + limit);
    }

    public static PlatformGovernanceException offboardingAlreadyActive(long tenantId) {
        return new PlatformGovernanceException(
                "IAM_OFFBOARDING_ALREADY_ACTIVE",
                409,
                "Tenant already has an active or completed offboarding job: " + tenantId);
    }

    public static PlatformGovernanceException offboardingNotFound(long tenantId) {
        return new PlatformGovernanceException(
                "IAM_OFFBOARDING_NOT_FOUND",
                404,
                "No active offboarding job found for tenant: " + tenantId);
    }

    public static PlatformGovernanceException offboardingCoolingActive(java.time.Instant coolingEndsAt) {
        return new PlatformGovernanceException(
                "IAM_OFFBOARDING_COOLING_ACTIVE",
                409,
                "Offboarding cooling period has not elapsed yet; eligible after " + coolingEndsAt);
    }

    public static PlatformGovernanceException offboardingConfirmMismatch(String expectedTenantCode) {
        return new PlatformGovernanceException(
                "IAM_OFFBOARDING_CONFIRM_MISMATCH",
                400,
                "Confirmation tenantCode does not match target tenant: " + expectedTenantCode);
    }

    public static PlatformGovernanceException invitationInvalid(String message) {
        return new PlatformGovernanceException("IAM_INVITATION_INVALID", 400, message);
    }

    public static PlatformGovernanceException invitationExpired() {
        return new PlatformGovernanceException(
                "IAM_INVITATION_EXPIRED",
                410,
                "Invitation activation token has expired");
    }
}
