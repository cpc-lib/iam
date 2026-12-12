package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.AuditLog;

import java.time.Instant;
import java.util.List;

public interface AuditLogRepository {

    AuditLog save(AuditLog auditLog);

    boolean saveIfSourceEventAbsent(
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
}
