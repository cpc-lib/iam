package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.command.RefreshRotationCommand;
import cc.ivera.iam.auth.application.model.SensitiveRefreshToken;
import cc.ivera.iam.auth.application.service.RefreshRotationPolicy;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredLoginDeliveryRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredRefreshTokenRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredSessionRow;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 刷新轮换事务内的令牌定位与行级锁定：展示令牌哈希、按哈希查令牌、锁定安全状态/登录投递/会话并校验归属唯一性。
 */
public final class RefreshRotationStateLocks {

    private final AuthPersistenceMapper mapper;
    private final HmacSha256RefreshTokenHasher refreshTokenHasher;

    public RefreshRotationStateLocks(
            AuthPersistenceMapper mapper,
            HmacSha256RefreshTokenHasher refreshTokenHasher) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.refreshTokenHasher = Objects.requireNonNull(
                refreshTokenHasher, "refreshTokenHasher must not be null");
    }

    public byte[] hashPresentedToken(RefreshRotationCommand command) {
        char[] presented = command.presentedTokenCopy();
        try (SensitiveRefreshToken token = new SensitiveRefreshToken(presented)) {
            return refreshTokenHasher.hash(token);
        } finally {
            Arrays.fill(presented, '\0');
        }
    }

    public StoredRefreshTokenRow findTokenByHash(byte[] tokenHash) {
        List<StoredRefreshTokenRow> matches = mapper.findRefreshTokenByHash(tokenHash);
        if (matches.size() > 1) {
            throw new RefreshRotationException(
                    "refresh token hash is not unique which must be impossible");
        }
        return matches.isEmpty() ? null : matches.get(0);
    }

    public long lockTokenVersion(StoredRefreshTokenRow token) {
        List<Long> versions = mapper.lockTokenVersion(token.tenantId(), token.userId());
        if (versions.size() != 1 || versions.get(0) == null || versions.get(0) <= 0) {
            throw new RefreshRotationException(
                    "authoritative user security state is missing or invalid");
        }
        return versions.get(0);
    }

    public void lockLoginDelivery(StoredRefreshTokenRow token) {
        List<StoredLoginDeliveryRow> deliveries = mapper.findLoginDeliveryForUpdate(
                token.tenantId(), token.sessionId());
        if (deliveries.size() > 1) {
            throw new RefreshRotationException("login delivery is not unique");
        }
        if (!deliveries.isEmpty() && deliveries.get(0).userId() != token.userId()) {
            throw new RefreshRotationException(
                    "refresh token points at a login delivery owned by another user");
        }
    }

    public StoredSessionRow findSessionForUpdate(StoredRefreshTokenRow token) {
        List<StoredSessionRow> sessions = mapper.findSessionForUpdate(
                token.tenantId(), token.sessionId());
        if (sessions.size() > 1) {
            throw new RefreshRotationException(
                    "login session is not unique which must be impossible");
        }
        if (!sessions.isEmpty() && sessions.get(0).userId() != token.userId()) {
            throw new RefreshRotationException(
                    "refresh token points at a session owned by another user");
        }
        return sessions.isEmpty() ? null : sessions.get(0);
    }

    public static RefreshRotationPolicy.RefreshTokenStatus tokenStatus(String status) {
        try {
            return RefreshRotationPolicy.RefreshTokenStatus.valueOf(status);
        } catch (IllegalArgumentException exception) {
            throw new RefreshRotationException("refresh token status is not recognized");
        }
    }

    public static RefreshRotationPolicy.SessionStatus sessionStatus(String status) {
        try {
            return RefreshRotationPolicy.SessionStatus.valueOf(status);
        } catch (IllegalArgumentException exception) {
            throw new RefreshRotationException("login session status is not recognized");
        }
    }
}
