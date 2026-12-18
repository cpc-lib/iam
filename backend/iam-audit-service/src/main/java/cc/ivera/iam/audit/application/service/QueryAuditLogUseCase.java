package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.application.query.AuditLogQuery;
import cc.ivera.iam.audit.domain.model.AuditLog;
import cc.ivera.iam.common.core.pagination.CursorPageCodec;
import cc.ivera.iam.common.core.pagination.CursorPageResult;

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

    public CursorPageResult<AuditLog> queryByCursor(AuditLogQuery query, String cursor) {
        Objects.requireNonNull(query, "query must not be null");
        int limit = CursorPageCodec.normalizeLimit(query.limit() > 0 ? query.limit() : null);
        Long cursorId = CursorPageCodec.decodeIdCursor(cursor);
        List<AuditLog> fetched = auditLogRepository.findByCriteriaCursor(
                query.tenantId(),
                query.actorId(),
                query.action(),
                query.traceId(),
                query.from(),
                query.to(),
                cursorId,
                limit + 1);
        return CursorPageResult.fromPlusOne(fetched, limit, AuditLog::id);
    }
}
