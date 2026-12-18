package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.AuditLog;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AuditLogRepository {

    /**
     * Persists the row on the tenant hash chain (spec §14.2.7) and returns the
     * computed digest. The whole chained write commits or rolls back atomically.
     */
    String save(AuditLog auditLog);

    /**
     * Idempotent chained write keyed by {@code (sourceService, sourceEventId)}.
     * Returns the computed digest of the inserted row, or empty when the source
     * event was already persisted (the chain is left untouched in that case).
     */
    Optional<String> saveIfSourceEventAbsent(
            AuditLog auditLog,
            String sourceService,
            long sourceEventId);

    List<AuditLog> findByCriteria(
            long tenantId,
            Long actorId,
            String action,
            String traceId,
            Instant from,
            Instant to,
            int limit);

    default List<AuditLog> findByCriteriaCursor(
            long tenantId,
            Long actorId,
            String action,
            String traceId,
            Instant from,
            Instant to,
            Long cursorId,
            int limit) {
        List<AuditLog> rows = findByCriteria(tenantId, actorId, action, traceId, from, to, limit * 2);
        return rows.stream()
                .filter(log -> cursorId == null || log.id() < cursorId)
                .limit(limit)
                .toList();
    }
}
