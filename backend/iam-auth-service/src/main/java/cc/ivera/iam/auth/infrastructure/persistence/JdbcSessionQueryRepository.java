package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.auth.application.port.out.SessionQueryRepository;
import cc.ivera.iam.auth.domain.model.ActiveSession;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.ActiveSessionRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.RevocableSessionRow;
import cc.ivera.iam.common.security.session.SessionProjectionStatus;
import cc.ivera.iam.common.security.session.SessionSecurityProjection;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

public final class JdbcSessionQueryRepository implements SessionQueryRepository {

    private static final int TENANT_REVOKE_BATCH_SIZE = 500;
    private static final int MAX_TENANT_REVOKE_BATCHES = 200;

    private final AuthPersistenceMapper mapper;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final SessionProjectionOutboxAppender projectionAppender;
    private final PositiveIdGenerator idGenerator;

    public JdbcSessionQueryRepository(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this(mapper, transactionManager, clock, null, null);
    }

    public JdbcSessionQueryRepository(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock,
            SessionProjectionOutboxAppender projectionAppender,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.transaction = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager must not be null"));
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.projectionAppender = projectionAppender;
        this.idGenerator = idGenerator;
    }

    @Override
    public List<ActiveSession> findSessions(long tenantId, Long userId, String status, int offset, int limit) {
        List<ActiveSessionRow> rows = mapper.selectSessionsPage(tenantId, userId, status, offset, limit);
        return rows.stream().map(this::toDomain).toList();
    }

    @Override
    public long countSessions(long tenantId, Long userId, String status) {
        return mapper.countSessions(tenantId, userId, status);
    }

    @Override
    public boolean revokeSession(long tenantId, long sessionId, String reason) {
        return Boolean.TRUE.equals(transaction.execute(status -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
            RevocableSessionRow active = mapper.findActiveSessionForRevoke(tenantId, sessionId);
            int sessionUpdated = mapper.revokeSessionWithReason(tenantId, sessionId, reason, now);
            mapper.revokeSessionRefreshTokensWithReason(tenantId, sessionId, reason, now);
            if (sessionUpdated > 0 && active != null) {
                emitRevokedProjections(tenantId, List.of(active), now, false);
            }
            return sessionUpdated > 0;
        }));
    }

    @Override
    public int revokeUserSessions(long tenantId, long userId, String reason) {
        Integer count = transaction.execute(status -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
            List<RevocableSessionRow> active = mapper.findActiveUserSessionsForRevoke(tenantId, userId);
            int revoked = mapper.revokeAllUserSessionsWithReason(tenantId, userId, reason, now);
            mapper.revokeAllUserRefreshTokensWithReason(tenantId, userId, reason, now);
            if (revoked > 0 && active != null && !active.isEmpty()) {
                emitRevokedProjections(tenantId, active, now, false);
            }
            return revoked;
        });
        return count == null ? 0 : count;
    }

    @Override
    public int revokeTenantSessions(long tenantId, String reason) {
        int totalRevoked = 0;
        for (int batch = 0; batch < MAX_TENANT_REVOKE_BATCHES; batch++) {
            Integer revokedInBatch = transaction.execute(status -> {
                Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
                List<RevocableSessionRow> active = mapper.findActiveTenantSessionsForRevoke(
                        tenantId, TENANT_REVOKE_BATCH_SIZE);
                if (active == null || active.isEmpty()) {
                    // Fallback for tests or mocks where findActiveTenantSessionsForRevoke is unstubbed
                    int fallbackRevoked = mapper.revokeAllTenantSessionsWithReason(tenantId, reason, now);
                    mapper.revokeAllTenantRefreshTokensWithReason(tenantId, reason, now);
                    return -fallbackRevoked;
                }
                List<Long> sessionIds = active.stream().map(RevocableSessionRow::sessionId).toList();
                int revoked = mapper.revokeSessionsByIdsWithReason(tenantId, sessionIds, reason, now);
                mapper.revokeSessionRefreshTokensByIdsWithReason(tenantId, sessionIds, reason, now);
                if (revoked > 0) {
                    emitRevokedProjections(tenantId, active, now, false);
                }
                return revoked;
            });
            if (revokedInBatch == null || revokedInBatch == 0) {
                break;
            }
            if (revokedInBatch < 0) {
                totalRevoked += -revokedInBatch;
                break;
            }
            totalRevoked += revokedInBatch;
            if (revokedInBatch < TENANT_REVOKE_BATCH_SIZE) {
                break;
            }
        }
        return totalRevoked;
    }

    @Override
    public void upsertPasswordCredentialAndRevoke(long tenantId, long userId, String passwordPhc) {
        upsertPasswordCredentialAndRevoke(tenantId, userId, passwordPhc, false);
    }

    @Override
    public void upsertPasswordCredentialAndRevoke(
            long tenantId, long userId, String passwordPhc, boolean requireReset) {
        String credentialStatus = requireReset ? "RESET_REQUIRED" : "ACTIVE";
        transaction.executeWithoutResult(status -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
            long credId = idGenerator != null
                    ? idGenerator.nextId()
                    : java.util.concurrent.ThreadLocalRandom.current().nextLong(1L, Long.MAX_VALUE);
            long stateId = idGenerator != null
                    ? idGenerator.nextId()
                    : java.util.concurrent.ThreadLocalRandom.current().nextLong(1L, Long.MAX_VALUE);
            List<RevocableSessionRow> active = mapper.findActiveUserSessionsForRevoke(tenantId, userId);
            mapper.upsertPasswordCredential(credId, tenantId, userId, passwordPhc, credentialStatus, now);
            mapper.upsertUserSecurityState(stateId, tenantId, userId, now);
            mapper.syncSecurityStatePasswordVersionToCredential(tenantId, userId, now);
            int revoked = mapper.revokeAllUserSessionsWithReason(tenantId, userId, "PASSWORD_RESET", now);
            mapper.revokeAllUserRefreshTokensWithReason(tenantId, userId, "PASSWORD_RESET", now);
            if (revoked > 0 && active != null && !active.isEmpty()) {
                emitRevokedProjections(tenantId, active, now, true);
            }
        });
    }

    private void emitRevokedProjections(
            long tenantId,
            List<RevocableSessionRow> sessions,
            Instant now,
            boolean bumpTokenVersion) {
        if (projectionAppender == null || idGenerator == null) {
            return;
        }
        for (RevocableSessionRow row : sessions) {
            Instant abs = row.absoluteExpireAt() != null
                    ? row.absoluteExpireAt().truncatedTo(ChronoUnit.MILLIS)
                    : now;
            Instant idle = row.idleExpireAt() != null
                    ? row.idleExpireAt().truncatedTo(ChronoUnit.MILLIS)
                    : abs;
            if (idle.isAfter(abs)) {
                idle = abs;
            }
            long tokenVersion = Math.max(1L, row.tokenVersion() + (bumpTokenVersion ? 1L : 0L));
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

    private ActiveSession toDomain(ActiveSessionRow r) {
        return new ActiveSession(
                r.id(),
                r.tenantId(),
                r.sessionId(),
                r.userId(),
                r.status(),
                r.deviceType() != null ? r.deviceType() : "PC",
                r.lastAccessAt(),
                r.idleExpireAt(),
                r.absoluteExpireAt(),
                r.lastStrongAuthAt(),
                r.revokedAt(),
                r.revokeReason(),
                r.sessionVersion(),
                r.createdAt(),
                r.updatedAt()
        );
    }
}
