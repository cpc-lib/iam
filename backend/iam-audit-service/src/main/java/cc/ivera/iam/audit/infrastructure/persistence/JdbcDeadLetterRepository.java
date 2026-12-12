package cc.ivera.iam.audit.infrastructure.persistence;

import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.audit.application.query.DeadLetterQuery;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.DeadLetterPersistenceMapper;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.DeadLetterRow;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** MyBatis-backed dead-letter ledger with idempotent append and CAS resolution. */
public class JdbcDeadLetterRepository implements DeadLetterRepository {

    private static final int MAX_CLEANUP_BATCH = 1000;

    private final DeadLetterPersistenceMapper mapper;

    public JdbcDeadLetterRepository(DeadLetterPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public boolean append(DeadLetterMessage message) {
        Objects.requireNonNull(message, "message must not be null");
        try {
            return mapper.insertDeadLetter(message) == 1;
        } catch (DuplicateKeyException exception) {
            // The same broker message was dead-lettered twice; the ledger keeps the first sighting.
            return false;
        }
    }

    @Override
    public Optional<DeadLetterMessage> findById(long tenantId, long deadLetterId) {
        return Optional.ofNullable(mapper.selectByIdForTenant(tenantId, deadLetterId)).map(this::toDomain);
    }

    @Override
    public List<DeadLetterMessage> findByCriteria(DeadLetterQuery query) {
        Objects.requireNonNull(query, "query must not be null");
        String status = query.status() == null || query.status().isBlank() ? null : query.status();
        String queueName = query.queueName() == null || query.queueName().isBlank() ? null : query.queueName();
        return mapper.selectByCriteria(query.tenantId(), status, queueName, query.limit()).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public boolean resolve(DeadLetterMessage resolved) {
        Objects.requireNonNull(resolved, "resolved must not be null");
        if (resolved.status() == DeadLetterStatus.PENDING) {
            throw new IllegalArgumentException("resolved status must be terminal");
        }
        if (resolved.resolvedBy() == null || resolved.resolvedAt() == null) {
            throw new IllegalArgumentException("resolved records must carry operator and timestamp");
        }
        return mapper.resolvePending(
                resolved.id(),
                resolved.version(),
                resolved.status().code(),
                resolved.replayCount(),
                resolved.resolvedBy(),
                resolved.resolutionNote(),
                resolved.resolvedAt()) == 1;
    }

    @Override
    public int deleteResolvedBefore(Instant cutoff, int limit) {
        Objects.requireNonNull(cutoff, "cutoff must not be null");
        if (limit < 1 || limit > MAX_CLEANUP_BATCH) {
            throw new IllegalArgumentException("limit must be 1.." + MAX_CLEANUP_BATCH);
        }
        return mapper.deleteResolvedBefore(cutoff, limit);
    }

    private DeadLetterMessage toDomain(DeadLetterRow row) {
        return new DeadLetterMessage(
                row.id(),
                row.tenantId(),
                row.queueName(),
                row.messageId(),
                row.originalQueue(),
                row.originalExchange(),
                row.routingKey(),
                row.eventType(),
                row.payload(),
                row.headersJson(),
                row.errorCode(),
                row.errorMessage(),
                DeadLetterStatus.fromCode(row.messageStatus()),
                row.replayCount(),
                row.resolutionNote(),
                row.firstSeenAt(),
                row.lastSeenAt(),
                row.resolvedAt(),
                row.resolvedBy(),
                row.version());
    }
}
