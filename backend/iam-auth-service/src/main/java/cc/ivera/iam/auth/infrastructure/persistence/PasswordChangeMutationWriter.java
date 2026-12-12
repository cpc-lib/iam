package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.command.ChangePasswordCommand;
import cc.ivera.iam.auth.application.port.out.LoginAuditOutboxAppender;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedCredentialRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedSecurityStateRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.PasswordChangeSessionRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredLoginDeliveryRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredRefreshTokenRow;
import cc.ivera.iam.common.security.session.SessionProjectionStatus;
import cc.ivera.iam.common.security.session.SessionSecurityProjection;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 密码变更的持久化写入：凭据口令、安全状态版本、其他会话吊销、投递确认与会话投影/审计外发。
 */
public final class PasswordChangeMutationWriter {

    private final AuthPersistenceMapper mapper;
    private final PositiveIdGenerator idGenerator;
    private final SessionProjectionOutboxAppender projectionAppender;
    private final LoginAuditOutboxAppender auditAppender;

    public PasswordChangeMutationWriter(
            AuthPersistenceMapper mapper,
            PositiveIdGenerator idGenerator,
            SessionProjectionOutboxAppender projectionAppender,
            LoginAuditOutboxAppender auditAppender) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.projectionAppender = Objects.requireNonNull(
                projectionAppender, "projectionAppender must not be null");
        this.auditAppender = Objects.requireNonNull(auditAppender, "auditAppender must not be null");
    }

    public void persistMutation(
            ChangePasswordCommand command,
            StoredRefreshTokenRow located,
            StoredLoginDeliveryRow delivery,
            LockedSecurityStateRow securityState,
            LockedCredentialRow credential,
            List<PasswordChangeSessionRow> activeSessions,
            PasswordChangeSessionRow currentSession,
            String newPasswordPhc,
            Instant now) {
        requireOneRow(mapper.updatePasswordCredential(
                located.tenantId(),
                located.userId(),
                newPasswordPhc,
                credential.passwordVersion(),
                now), "password credential update");
        requireOneRow(mapper.advanceSecurityStateForPasswordChange(
                located.tenantId(),
                located.userId(),
                securityState.tokenVersion(),
                securityState.passwordVersion(),
                now), "security-state version update");

        List<PasswordChangeSessionRow> revokedSessions = new ArrayList<>();
        for (PasswordChangeSessionRow session : activeSessions) {
            if (session.sessionId() != located.sessionId()) {
                revokedSessions.add(session);
            }
        }
        if (!revokedSessions.isEmpty()) {
            List<Long> revokedSessionIds = revokedSessions.stream()
                    .map(PasswordChangeSessionRow::sessionId)
                    .toList();
            int revoked = mapper.revokeSessionsForPasswordChange(
                    located.tenantId(), located.userId(), revokedSessionIds, now);
            if (revoked != revokedSessions.size()) {
                throw new PasswordChangeException(
                        "other-session revoke did not affect every locked active session");
            }
            mapper.revokeSessionRefreshTokensForPasswordChange(
                    located.tenantId(), located.userId(), revokedSessionIds, now);
        }

        if (delivery != null && "PENDING".equals(delivery.deliveryStatus())) {
            requireOneRow(mapper.confirmLoginDelivery(
                    located.tenantId(), located.sessionId(), now),
                    "login delivery confirmation");
        }

        long newTokenVersion = securityState.tokenVersion() + 1;
        projectionAppender.append(
                idGenerator.nextId(),
                projection(
                        located,
                        currentSession,
                        newTokenVersion,
                        currentSession.sessionVersion(),
                        SessionProjectionStatus.ACTIVE),
                now);
        for (PasswordChangeSessionRow revokedSession : revokedSessions) {
            projectionAppender.append(
                    idGenerator.nextId(),
                    projection(
                            located,
                            revokedSession,
                            newTokenVersion,
                            revokedSession.sessionVersion() + 1,
                            SessionProjectionStatus.REVOKED),
                    now);
        }
        auditAppender.appendPasswordChanged(
                idGenerator.nextId(),
                located.tenantId(),
                located.userId(),
                located.sessionId(),
                currentSession.sessionVersion(),
                command.requestId(),
                now);
    }

    private SessionSecurityProjection projection(
            StoredRefreshTokenRow currentToken,
            PasswordChangeSessionRow session,
            long tokenVersion,
            long sessionVersion,
            SessionProjectionStatus status) {
        return new SessionSecurityProjection(
                currentToken.tenantId(),
                currentToken.userId(),
                session.sessionId(),
                tokenVersion,
                sessionVersion,
                status,
                session.idleExpireAt(),
                session.absoluteExpireAt());
    }

    private static void requireOneRow(int updated, String operation) {
        if (updated != 1) {
            throw new PasswordChangeException(operation + " did not affect exactly one row");
        }
    }
}
