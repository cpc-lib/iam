package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.application.query.AuditLogQuery;
import cc.ivera.iam.audit.domain.model.AuditLog;

import java.util.List;
import java.util.Objects;

public final class QueryAuditLogUseCase {

    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 500;

    private final AuditLogRepository auditLogRepository;

    public QueryAuditLogUseCase(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
    }

    public List<AuditLog> query(AuditLogQuery query) {
        Objects.requireNonNull(query, "query must not be null");
        int limit = query.limit() > 0
                ? Math.min(query.limit(), MAX_LIMIT)
                : DEFAULT_LIMIT;
        return auditLogRepository.findByCriteria(
                query.tenantId(),
                query.actorId(),
                query.action(),
                query.traceId(),
                query.from(),
                query.to(),
                limit);
    }
}
