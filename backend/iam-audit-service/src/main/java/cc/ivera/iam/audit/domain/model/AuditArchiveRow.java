package cc.ivera.iam.audit.domain.model;

import java.time.Instant;

/**
 * Full audit log projection used for cold-archive export. Carries all columns of
 * {@code iam_audit_log}, including the provenance fields that the online read
 * model omits, so the archived Parquet remains a faithful, queryable copy.
 */
public record AuditArchiveRow(
        long id,
        long tenantId,
        Long actorId,
        String action,
        String resourceType,
        Long resourceId,
        String detail,
        String traceId,
        Instant createdAt,
        String sourceService,
        Long sourceEventId) {
}
