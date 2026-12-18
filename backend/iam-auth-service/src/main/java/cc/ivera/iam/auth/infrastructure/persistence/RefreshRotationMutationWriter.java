package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredRefreshTokenRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredSessionRow;
import cc.ivera.iam.common.security.session.SessionProjectionStatus;
import cc.ivera.iam.common.security.session.SessionSecurityProjection;

import java.time.Instant;
import java.util.Objects;

/**
 * 刷新轮换的持久化写入：CAS 标记旧令牌、写入后继令牌、滑动会话空闲窗口、确认登录投递、会话投影外发与重放族吊销。
 */
public final class RefreshRotationMutationWriter {

    private final AuthPersistenceMapper mapper;
    private final PositiveIdGenerator idGenerator;
    private final SessionProjectionOutboxAppender projectionAppender;

    public RefreshRotationMutationWriter(
            AuthPersistenceMapper mapper,
            PositiveIdGenerator idGenerator,
            SessionProjectionOutboxAppender projectionAppender) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.projectionAppender = Objects.requireNonNull(
                projectionAppender, "projectionAppender must not be null");
    }

    /**
     * CAS 将展示令牌置为 ROTATED；返回 false 表示并发已轮换或状态不再可用。
     */
    public boolean casRotatePresentedToken(StoredRefreshTokenRow token, long successorId, Instant now) {
        return mapper.rotateRefreshToken(
                successorId, now, token.id(), token.tenantId()) == 1;
    }

    public void insertSuccessorToken(
            StoredRefreshTokenRow token,
            long successorId,
            byte[] successorHash,
            Instant now,
            Instant expiry) {
        int updated = mapper.insertSuccessorRefreshToken(
                successorId,
                token.tenantId(),
                token.userId(),
                token.sessionId(),
                token.tokenFamilyId(),
                successorHash,
                token.id(),
                now,
                expiry);
        requireOneRow(updated, "successor refresh token insert");
    }

    public void slideSessionAndConfirmDelivery(
            StoredRefreshTokenRow token,
            Instant now,
            Instant newIdleExpiry) {
        int slid = mapper.slideSession(
                token.tenantId(), token.sessionId(), now, newIdleExpiry);
        requireOneRow(slid, "session idle slide");
        // A valid refresh cookie proves the original login response reached this client.
        mapper.confirmLoginDelivery(token.tenantId(), token.sessionId(), now);
    }

    public void appendActiveProjection(
            StoredRefreshTokenRow token,
            StoredSessionRow session,
            long tokenVersion,
            long successorSessionVersion,
            Instant newIdleExpiry,
            Instant now) {
        projectionAppender.append(
                idGenerator.nextId(),
                new SessionSecurityProjection(
                        token.tenantId(),
                        token.userId(),
                        token.sessionId(),
                        tokenVersion,
                        successorSessionVersion,
                        SessionProjectionStatus.ACTIVE,
                        newIdleExpiry,
                        session.absoluteExpireAt()),
                now);
    }

    /**
     * 重放检测：标记展示令牌被复用、吊销整个令牌族，并连带吊销会话（会话吊销成功才外发投影）。
     */
    public void revokeFamily(
            StoredRefreshTokenRow token,
            StoredSessionRow session,
            long tokenVersion,
            Instant now) {
        mapper.markPresentedTokenReused(token.id(), token.tenantId(), now);
        mapper.revokeRefreshTokenFamily(token.tenantId(), token.tokenFamilyId(), now);
        if (session != null) {
            int revoked = mapper.revokeSessionForTokenReuse(
                    token.tenantId(), token.sessionId(), now);
            if (revoked == 1) {
                projectionAppender.append(
                        idGenerator.nextId(),
                        new SessionSecurityProjection(
                                token.tenantId(),
                                token.userId(),
                                token.sessionId(),
                                tokenVersion,
                                session.sessionVersion() + 1,
                                SessionProjectionStatus.REVOKED,
                                session.idleExpireAt(),
                                session.absoluteExpireAt()),
                        now);
            }
        }
    }

    private static void requireOneRow(int updated, String operation) {
        if (updated != 1) {
            throw new RefreshRotationException(
                    operation + " did not affect exactly one row");
        }
    }
}
