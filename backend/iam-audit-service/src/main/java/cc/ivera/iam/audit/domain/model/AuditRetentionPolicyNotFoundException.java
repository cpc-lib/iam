package cc.ivera.iam.audit.domain.model;

/**
 * Raised when a tenant has no audit retention policy configured. Mapped to
 * {@code 404 IAM_AUDIT_RETENTION_NOT_FOUND} by the service exception handler.
 */
public final class AuditRetentionPolicyNotFoundException extends RuntimeException {

    public AuditRetentionPolicyNotFoundException(long tenantId) {
        super("audit retention policy not found for tenant " + tenantId);
    }
}
