package cc.ivera.iam.audit.interfaces.rest.dto;

public record AuditChainVerificationResponse(
        long tenantId,
        int verifiedCount,
        Long firstBrokenLogId,
        boolean consistent) {
}
