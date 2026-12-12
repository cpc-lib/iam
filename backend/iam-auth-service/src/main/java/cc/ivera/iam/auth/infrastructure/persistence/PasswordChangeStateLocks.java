package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.domain.exception.PasswordChangeRejectedException;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedCredentialRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedSecurityStateRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.PasswordChangeSessionRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredLoginDeliveryRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredRefreshTokenRow;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 密码变更事务内的行级锁定与一致性校验：登录投递、安全状态、凭据、活跃会话与当前刷新令牌。
 */
public final class PasswordChangeStateLocks {

    private final AuthPersistenceMapper mapper;

    public PasswordChangeStateLocks(AuthPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    public StoredLoginDeliveryRow lockLoginDelivery(StoredRefreshTokenRow token) {
        List<StoredLoginDeliveryRow> rows = mapper.findLoginDeliveryForUpdate(
                token.tenantId(), token.sessionId());
        if (rows.size() > 1) {
            throw new PasswordChangeException("login delivery is not unique");
        }
        if (rows.isEmpty()) {
            return null;
        }
        StoredLoginDeliveryRow delivery = rows.get(0);
        if (delivery.tenantId() != token.tenantId()
                || delivery.userId() != token.userId()
                || delivery.sessionId() != token.sessionId()) {
            throw new PasswordChangeException("login delivery ownership is inconsistent");
        }
        return delivery;
    }

    public LockedSecurityStateRow lockSecurityState(StoredRefreshTokenRow token) {
        List<LockedSecurityStateRow> rows = mapper.findSecurityStateForUpdate(
                token.tenantId(), token.userId());
        if (rows.size() != 1) {
            throw new PasswordChangeException("authoritative security state is missing or duplicated");
        }
        LockedSecurityStateRow state = rows.get(0);
        if (state.tokenVersion() <= 0 || state.passwordVersion() <= 0) {
            throw new PasswordChangeException("authoritative security versions are invalid");
        }
        return state;
    }

    public LockedCredentialRow lockCredential(StoredRefreshTokenRow token) {
        List<LockedCredentialRow> rows = mapper.findCredentialForUpdate(
                token.tenantId(), token.userId());
        if (rows.size() > 1) {
            throw new PasswordChangeException("password credential is duplicated");
        }
        if (rows.isEmpty() || !"ACTIVE".equals(rows.get(0).status())) {
            throw new PasswordChangeRejectedException();
        }
        LockedCredentialRow credential = rows.get(0);
        if (credential.passwordPhc() == null || credential.passwordPhc().isBlank()) {
            throw new PasswordChangeException("active credential has no password PHC");
        }
        return credential;
    }

    public List<PasswordChangeSessionRow> lockActiveSessions(StoredRefreshTokenRow token) {
        List<PasswordChangeSessionRow> sessions = mapper.findActiveSessionsForPasswordChange(
                token.tenantId(), token.userId());
        Set<Long> sessionIds = new HashSet<>();
        for (PasswordChangeSessionRow session : sessions) {
            if (session.sessionId() <= 0
                    || session.sessionVersion() <= 0
                    || session.idleExpireAt() == null
                    || session.absoluteExpireAt() == null
                    || session.idleExpireAt().isAfter(session.absoluteExpireAt())
                    || !sessionIds.add(session.sessionId())) {
                throw new PasswordChangeException("active login-session state is invalid");
            }
        }
        return sessions;
    }

    public StoredRefreshTokenRow lockCurrentRefresh(byte[] tokenHash) {
        return PasswordChangeSessionLocator.uniqueToken(
                mapper.findRefreshTokenByHashForUpdate(tokenHash));
    }

    public PasswordChangeSessionRow requireCurrentSession(
            StoredRefreshTokenRow token,
            List<PasswordChangeSessionRow> sessions,
            Instant now) {
        for (PasswordChangeSessionRow session : sessions) {
            if (session.sessionId() == token.sessionId()) {
                if (!session.idleExpireAt().isAfter(now)
                        || !session.absoluteExpireAt().isAfter(now)) {
                    throw new PasswordChangeRejectedException();
                }
                return session;
            }
        }
        throw new PasswordChangeRejectedException();
    }

    public void requireCurrentRefresh(
            StoredRefreshTokenRow located,
            StoredRefreshTokenRow locked,
            Instant now) {
        if (locked == null
                || locked.id() != located.id()
                || locked.tenantId() != located.tenantId()
                || locked.userId() != located.userId()
                || locked.sessionId() != located.sessionId()
                || !"ACTIVE".equals(locked.status())
                || !locked.expireAt().isAfter(now)) {
            throw new PasswordChangeRejectedException();
        }
    }

    public void requireUsableDelivery(
            StoredRefreshTokenRow token,
            StoredLoginDeliveryRow delivery,
            Instant now) {
        if (delivery == null || "CONFIRMED".equals(delivery.deliveryStatus())) {
            return;
        }
        if (!"PENDING".equals(delivery.deliveryStatus())
                || !delivery.confirmBefore().isAfter(now)) {
            throw new PasswordChangeRejectedException();
        }
        if (delivery.tenantId() != token.tenantId()
                || delivery.userId() != token.userId()
                || delivery.sessionId() != token.sessionId()) {
            throw new PasswordChangeException("login delivery ownership is inconsistent");
        }
    }

    public void requireConsistentVersions(
            LockedSecurityStateRow securityState,
            LockedCredentialRow credential) {
        if (credential.passwordVersion() <= 0
                || credential.passwordVersion() != securityState.passwordVersion()) {
            throw new PasswordChangeException("credential and security password versions differ");
        }
    }
}
