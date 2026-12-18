package cc.ivera.iam.audit.infrastructure.persistence;

import cc.ivera.iam.audit.application.port.out.AuditChainPort;
import cc.ivera.iam.audit.application.port.out.AuditLogRepository;
import cc.ivera.iam.audit.domain.model.AuditChainAnchor;
import cc.ivera.iam.audit.domain.model.AuditDigest;
import cc.ivera.iam.audit.domain.model.AuditLog;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Chained write paths for {@code iam_audit_log} (spec §14.2.7). Every write
 * locks the tenant anchor, computes the SHA-256 digest, inserts the row with
 * its {@code prev_digest}/{@code digest} pair and advances the anchor inside
 * one transaction — a failure anywhere rolls the whole write back, so an
 * unchained row can never be persisted.
 */
public class JdbcAuditLogRepository implements AuditLogRepository {

    private final AuditLogPersistenceMapper mapper;
    private final AuditChainPort auditChainPort;

    public JdbcAuditLogRepository(AuditLogPersistenceMapper mapper, AuditChainPort auditChainPort) {
        this.mapper = Objects.requireNonNull(mapper);
        this.auditChainPort = Objects.requireNonNull(auditChainPort);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String save(AuditLog auditLog) {
        AuditChainAnchor anchor = auditChainPort.lockAnchor(auditLog.tenantId()).orElse(null);
        String prevDigest = anchor == null ? AuditDigest.GENESIS : anchor.lastDigest();
        String digest = AuditDigest.compute(prevDigest, auditLog, null, null);
        int updated = mapper.insertAuditLogChained(
                auditLog.id(),
                auditLog.tenantId(),
                auditLog.actorId(),
                auditLog.action(),
                auditLog.resourceType(),
                auditLog.resourceId(),
                auditLog.detail(),
                auditLog.traceId(),
                auditLog.createdAt(),
                prevDigest,
                digest);
        if (updated != 1) {
            throw new IllegalStateException("audit log insert did not affect exactly one row");
        }
        auditChainPort.upsertAnchor(nextAnchor(auditLog, anchor, digest));
        return digest;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Optional<String> saveIfSourceEventAbsent(
            AuditLog auditLog,
            String sourceService,
            long sourceEventId) {
        if (mapper.selectIdBySourceEvent(sourceService, sourceEventId) != null) {
            return Optional.empty();
        }
        AuditChainAnchor anchor = auditChainPort.lockAnchor(auditLog.tenantId()).orElse(null);
        String prevDigest = anchor == null ? AuditDigest.GENESIS : anchor.lastDigest();
        String digest = AuditDigest.compute(prevDigest, auditLog, sourceService, sourceEventId);
        try {
            int inserted = mapper.insertAuditLogChainedIfSourceEventAbsent(
                    auditLog.id(),
                    auditLog.tenantId(),
                    auditLog.actorId(),
                    auditLog.action(),
                    auditLog.resourceType(),
                    auditLog.resourceId(),
                    auditLog.detail(),
                    auditLog.traceId(),
                    auditLog.createdAt(),
                    sourceService,
                    sourceEventId,
                    prevDigest,
                    digest);
            if (inserted != 1) {
                throw new IllegalStateException("audit log insert did not affect exactly one row");
            }
        } catch (DuplicateKeyException exception) {
            Long existingId = mapper.selectIdBySourceEvent(sourceService, sourceEventId);
            if (existingId != null) {
                return Optional.empty();
            }
            throw exception;
        }
        auditChainPort.upsertAnchor(nextAnchor(auditLog, anchor, digest));
        return Optional.of(digest);
    }

    @Override
    public List<AuditLog> findByCriteria(
            long tenantId,
            Long actorId,
            String action,
            String traceId,
            Instant from,
            Instant to,
            int limit) {
        String normalizedAction = action == null || action.isBlank() ? null : action;
        String normalizedTraceId = traceId == null || traceId.isBlank() ? null : traceId;
        return mapper.selectByCriteria(
                tenantId, actorId, normalizedAction, normalizedTraceId, from, to, limit);
    }

    @Override
    public List<AuditLog> findByCriteriaCursor(
            long tenantId,
            Long actorId,
            String action,
            String traceId,
            Instant from,
            Instant to,
            Long cursorId,
            int limit) {
        String normalizedAction = action == null || action.isBlank() ? null : action;
        String normalizedTraceId = traceId == null || traceId.isBlank() ? null : traceId;
        return mapper.selectByCriteriaCursor(
                tenantId, actorId, normalizedAction, normalizedTraceId, from, to, cursorId, limit);
    }

    private static AuditChainAnchor nextAnchor(AuditLog auditLog, AuditChainAnchor current, String digest) {
        return new AuditChainAnchor(
                auditLog.tenantId(),
                digest,
                auditLog.id(),
                current == null ? 0L : current.version());
    }
}
