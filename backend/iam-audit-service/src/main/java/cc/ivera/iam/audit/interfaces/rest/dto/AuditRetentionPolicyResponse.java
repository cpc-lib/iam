package cc.ivera.iam.audit.interfaces.rest.dto;

import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;

import java.time.Instant;

public record AuditRetentionPolicyResponse(
        long tenantId,
        int retentionDays,
        Instant updatedAt) {

    public static AuditRetentionPolicyResponse from(AuditRetentionPolicy policy) {
        return new AuditRetentionPolicyResponse(
                policy.tenantId(),
                policy.retentionDays(),
                policy.updatedAt());
    }
}
