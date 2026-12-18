package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.command.RefreshRotationCommand;
import cc.ivera.iam.auth.application.model.IssuedLoginSession;
import cc.ivera.iam.auth.application.model.RefreshRotationResult;
import cc.ivera.iam.auth.application.model.SensitiveRefreshToken;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.RefreshTokenRotator;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.auth.application.service.RefreshRotationPolicy;
import cc.ivera.iam.auth.infrastructure.properties.SessionIssuanceProperties;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredRefreshTokenRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredSessionRow;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;
import cc.ivera.iam.auth.infrastructure.security.SecureOpaqueRefreshTokenGenerator;
import cc.ivera.iam.common.security.access.AccessTokenSigner;
import cc.ivera.iam.common.security.access.AccessTokenSigningRequest;
import cc.ivera.iam.common.security.access.SignedAccessToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/**
 * Owns the commit-before-return transaction for RFC 9700 refresh rotation:
 * CAS the presented token to ROTATED, insert exactly one successor, slide the
 * session idle window, append the session projection outbox event and only
 * then hand out the new credential pair. Replay of a rotated token revokes the
 * whole family, the session included.
 */
public final class TransactionalJdbcRefreshTokenRotator implements RefreshTokenRotator {

    private final TransactionTemplate transaction;
    private final AccessTokenSigner accessTokenSigner;
    private final PositiveIdGenerator idGenerator;
    private final SecureOpaqueRefreshTokenGenerator refreshTokenGenerator;
    private final HmacSha256RefreshTokenHasher refreshTokenHasher;
    private final RefreshRotationPolicy policy;
    private final Clock clock;
    private final SessionIssuanceProperties properties;
    private final RefreshRotationStateLocks stateLocks;
    private final RefreshRotationMutationWriter mutationWriter;

    public TransactionalJdbcRefreshTokenRotator(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            AccessTokenSigner accessTokenSigner,
            PositiveIdGenerator idGenerator,
            SecureOpaqueRefreshTokenGenerator refreshTokenGenerator,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            SessionProjectionOutboxAppender projectionAppender,
            Clock clock,
            SessionIssuanceProperties properties) {
        this(
                mapper,
                transactionManager,
                accessTokenSigner,
                idGenerator,
                refreshTokenGenerator,
                refreshTokenHasher,
                projectionAppender,
                new RefreshRotationPolicy(),
                clock,
                properties);
    }

    TransactionalJdbcRefreshTokenRotator(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            AccessTokenSigner accessTokenSigner,
            PositiveIdGenerator idGenerator,
            SecureOpaqueRefreshTokenGenerator refreshTokenGenerator,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            SessionProjectionOutboxAppender projectionAppender,
            RefreshRotationPolicy policy,
            Clock clock,
            SessionIssuanceProperties properties) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        this.transaction = new TransactionTemplate(Objects.requireNonNull(
                transactionManager, "transactionManager must not be null"));
        this.accessTokenSigner = Objects.requireNonNull(
                accessTokenSigner, "accessTokenSigner must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.refreshTokenGenerator = Objects.requireNonNull(
                refreshTokenGenerator, "refreshTokenGenerator must not be null");
        this.refreshTokenHasher = Objects.requireNonNull(
                refreshTokenHasher, "refreshTokenHasher must not be null");
        this.policy = Objects.requireNonNull(policy, "policy must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.stateLocks = new RefreshRotationStateLocks(mapper, refreshTokenHasher);
        this.mutationWriter = new RefreshRotationMutationWriter(
                mapper, idGenerator, projectionAppender);
        properties.validateEnabled();
        if (!properties.isEnabled()) {
            throw new IllegalStateException("session issuance properties are not enabled");
        }
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(Math.toIntExact(properties.getTransactionTimeout().toSeconds()));
    }

    @Override
    public RefreshRotationResult rotate(RefreshRotationCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        SensitiveRefreshToken[] generated = new SensitiveRefreshToken[1];
        try {
            RefreshRotationResult result = transaction.execute(
                    status -> rotateInsideTransaction(command, generated));
            if (result == null) {
                throw new RefreshRotationException(
                        "refresh rotation transaction returned no result");
            }
            return result;
        } catch (RuntimeException exception) {
            if (generated[0] != null) {
                generated[0].destroy();
            }
            if (exception instanceof SessionIssuanceException issuanceException) {
                throw issuanceException;
            }
            throw new RefreshRotationException("refresh rotation failed", exception);
        } finally {
            command.destroy();
        }
    }

    private RefreshRotationResult rotateInsideTransaction(
            RefreshRotationCommand command,
            SensitiveRefreshToken[] generated) {
        Instant now = Instant.ofEpochMilli(clock.instant().toEpochMilli());

        byte[] presentedHash = stateLocks.hashPresentedToken(command);
        final StoredRefreshTokenRow token;
        try {
            token = stateLocks.findTokenByHash(presentedHash);
        } finally {
            Arrays.fill(presentedHash, (byte) 0);
        }
        if (token == null) {
            return RefreshRotationResult.rejected();
        }

        stateLocks.lockLoginDelivery(token);
        long tokenVersion = stateLocks.lockTokenVersion(token);
        StoredSessionRow session = stateLocks.findSessionForUpdate(token);

        RefreshRotationPolicy.Decision decision = session == null
                ? RefreshRotationPolicy.Decision.REUSE_DETECTED
                : policy.decide(
                        new RefreshRotationPolicy.RefreshTokenState(
                                RefreshRotationStateLocks.tokenStatus(token.status()), token.expireAt()),
                        new RefreshRotationPolicy.SessionState(
                                RefreshRotationStateLocks.sessionStatus(session.status()),
                                session.idleExpireAt(),
                                session.absoluteExpireAt()),
                        now);

        return switch (decision) {
            case ROTATE -> rotateActiveToken(token, session, tokenVersion, now, generated);
            case REUSE_DETECTED -> {
                mutationWriter.revokeFamily(token, session, tokenVersion, now);
                yield RefreshRotationResult.rejected();
            }
            case REJECT -> RefreshRotationResult.rejected();
        };
    }

    private RefreshRotationResult rotateActiveToken(
            StoredRefreshTokenRow token,
            StoredSessionRow session,
            long tokenVersion,
            Instant now,
            SensitiveRefreshToken[] generated) {
        SensitiveRefreshToken successor = refreshTokenGenerator.generate();
        generated[0] = successor;
        byte[] successorHash = refreshTokenHasher.hash(successor);
        try {
            long successorId = idGenerator.nextId();
            if (!mutationWriter.casRotatePresentedToken(token, successorId, now)) {
                generated[0] = null;
                successor.destroy();
                mutationWriter.revokeFamily(token, session, tokenVersion, now);
                return RefreshRotationResult.rejected();
            }

            Instant successorExpiry = earliest(
                    now.plus(properties.getRefreshTokenTtl()), session.absoluteExpireAt());
            mutationWriter.insertSuccessorToken(
                    token, successorId, successorHash, now, successorExpiry);

            Instant newIdleExpiry = earliest(
                    now.plus(properties.getIdleTtl()), session.absoluteExpireAt());
            mutationWriter.slideSessionAndConfirmDelivery(token, now, newIdleExpiry);

            long successorSessionVersion = session.sessionVersion() + 1;
            mutationWriter.appendActiveProjection(
                    token, session, tokenVersion, successorSessionVersion, newIdleExpiry, now);

            SignedAccessToken accessToken = accessTokenSigner.sign(
                    new AccessTokenSigningRequest(
                            token.tenantId(),
                            token.userId(),
                            token.sessionId(),
                            tokenVersion,
                            successorSessionVersion));
            validateSignedAccessToken(accessToken, now, session.absoluteExpireAt());

            generated[0] = null;
            return RefreshRotationResult.rotated(new IssuedLoginSession(
                    accessToken.compact(),
                    accessToken.expiresInSeconds(),
                    successor,
                    Duration.between(now, successorExpiry).toSeconds(),
                    token.sessionId(),
                    token.userId(),
                    token.tenantId()));
        } finally {
            Arrays.fill(successorHash, (byte) 0);
        }
    }

    private static Instant earliest(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private static void validateSignedAccessToken(
            SignedAccessToken token,
            Instant transactionTime,
            Instant sessionAbsoluteExpiry) {
        Objects.requireNonNull(token, "accessTokenSigner returned null");
        Duration allowedSkew = Duration.ofSeconds(30);
        if (token.issuedAt().isBefore(transactionTime.minus(allowedSkew))
                || token.issuedAt().isAfter(transactionTime.plus(allowedSkew))
                || token.expiresAt().isAfter(sessionAbsoluteExpiry)) {
            throw new RefreshRotationException(
                    "signed access-token time is inconsistent with the rotation transaction");
        }
    }
}
