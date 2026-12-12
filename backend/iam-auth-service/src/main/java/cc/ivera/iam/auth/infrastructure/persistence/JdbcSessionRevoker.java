package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.auth.application.port.out.SessionRevoker;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.RevocableSessionRow;
import cc.ivera.iam.common.security.session.SessionProjectionStatus;
import cc.ivera.iam.common.security.session.SessionSecurityProjection;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

public final class JdbcSessionRevoker implements SessionRevoker {

    private final AuthPersistenceMapper mapper;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final SessionProjectionOutboxAppender projectionAppender;
    private final PositiveIdGenerator idGenerator;

    public JdbcSessionRevoker(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this(mapper, transactionManager, clock, null, null);
    }

    public JdbcSessionRevoker(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock,
            SessionProjectionOutboxAppender projectionAppender,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.transaction = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.clock = Objects.requireNonNull(clock);
        this.projectionAppender = projectionAppender;
        this.idGenerator = idGenerator;
    }

    @Override
    public void revokeSession(long tenantId, long sessionId) {
        transaction.executeWithoutResult(status -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
            RevocableSessionRow active = mapper.findActiveSessionForRevoke(tenantId, sessionId);
            int updated = mapper.revokeSession(tenantId, sessionId, now);
            mapper.revokeSessionRefreshTokens(tenantId, sessionId, now);
            if (updated > 0 && active != null && projectionAppender != null && idGenerator != null) {
                appendRevokedProjection(tenantId, active, now);
            }
        });
    }

    private void appendRevokedProjection(long tenantId, RevocableSessionRow row, Instant now) {
        Instant abs = row.absoluteExpireAt() != null
                ? row.absoluteExpireAt().truncatedTo(ChronoUnit.MILLIS)
                : now;
        Instant idle = row.idleExpireAt() != null
                ? row.idleExpireAt().truncatedTo(ChronoUnit.MILLIS)
                : abs;
        if (idle.isAfter(abs)) {
            idle = abs;
        }
        long tokenVersion = Math.max(1L, row.tokenVersion());
        long nextSessionVersion = Math.max(1L, row.sessionVersion() + 1L);
        projectionAppender.append(
                idGenerator.nextId(),
                new SessionSecurityProjection(
                        tenantId,
                        row.userId(),
                        row.sessionId(),
                        tokenVersion,
                        nextSessionVersion,
                        SessionProjectionStatus.REVOKED,
                        idle,
                        abs),
                now);
    }
}
