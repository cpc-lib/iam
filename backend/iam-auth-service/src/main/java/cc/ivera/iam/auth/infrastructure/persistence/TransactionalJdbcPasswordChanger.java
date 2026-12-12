package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.command.ChangePasswordCommand;
import cc.ivera.iam.auth.application.port.in.ChangePasswordUseCase;
import cc.ivera.iam.auth.application.port.out.LoginAuditOutboxAppender;
import cc.ivera.iam.auth.application.port.out.PasswordHasher;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.auth.application.service.PasswordChangePolicy;
import cc.ivera.iam.auth.domain.exception.PasswordChangeRejectedException;
import cc.ivera.iam.auth.domain.exception.PasswordPolicyViolationException;
import cc.ivera.iam.auth.infrastructure.config.SessionIssuanceProperties;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedCredentialRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.LockedSecurityStateRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.PasswordChangeSessionRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredLoginDeliveryRow;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper.StoredRefreshTokenRow;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Changes one credential and advances every related revocation fence in one
 * relation transaction. A signed Gateway principal and the refresh cookie
 * must identify the same current session that remains active.
 */
public final class TransactionalJdbcPasswordChanger implements ChangePasswordUseCase {

    private final TransactionTemplate transaction;
    private final PasswordChangePolicy passwordPolicy;
    private final Clock clock;
    private final PasswordChangeSessionLocator sessionLocator;
    private final PasswordChangeStateLocks stateLocks;
    private final PasswordChangeCredentialValidator credentialValidator;
    private final PasswordChangeMutationWriter mutationWriter;

    public TransactionalJdbcPasswordChanger(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            PasswordHasher passwordHasher,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            PositiveIdGenerator idGenerator,
            SessionProjectionOutboxAppender projectionAppender,
            LoginAuditOutboxAppender auditAppender,
            Clock clock,
            SessionIssuanceProperties properties) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        this.transaction = new TransactionTemplate(Objects.requireNonNull(
                transactionManager, "transactionManager must not be null"));
        this.passwordPolicy = new PasswordChangePolicy();
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.sessionLocator = new PasswordChangeSessionLocator(mapper, refreshTokenHasher, clock);
        this.stateLocks = new PasswordChangeStateLocks(mapper);
        this.credentialValidator = new PasswordChangeCredentialValidator(passwordHasher);
        this.mutationWriter = new PasswordChangeMutationWriter(
                mapper, idGenerator, projectionAppender, auditAppender);
        Objects.requireNonNull(properties, "properties must not be null").validateEnabled();
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(Math.toIntExact(properties.getTransactionTimeout().toSeconds()));
    }

    @Override
    public void changePassword(ChangePasswordCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        byte[] tokenHash = null;
        try {
            tokenHash = sessionLocator.hashPresentedToken(command);
            StoredRefreshTokenRow located = sessionLocator.locateCurrentToken(tokenHash);
            if (located == null || !sessionLocator.matchesTrustedSession(command, located)) {
                credentialValidator.verifyCurrentPasswordAgainstDummy(command);
                throw new PasswordChangeRejectedException();
            }
            byte[] transactionHash = tokenHash;
            transaction.executeWithoutResult(status -> changeInsideTransaction(
                    command, located, transactionHash));
        } catch (PasswordChangeRejectedException | PasswordPolicyViolationException exception) {
            throw exception;
        } catch (PasswordChangeException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new PasswordChangeException("password change transaction failed", exception);
        } finally {
            if (tokenHash != null) {
                Arrays.fill(tokenHash, (byte) 0);
            }
            command.destroy();
        }
    }

    private void changeInsideTransaction(
            ChangePasswordCommand command,
            StoredRefreshTokenRow located,
            byte[] tokenHash) {
        Instant now = Instant.ofEpochMilli(clock.instant().toEpochMilli());

        StoredLoginDeliveryRow delivery = stateLocks.lockLoginDelivery(located);
        LockedSecurityStateRow securityState = stateLocks.lockSecurityState(located);
        LockedCredentialRow credential = stateLocks.lockCredential(located);
        List<PasswordChangeSessionRow> activeSessions = stateLocks.lockActiveSessions(located);
        StoredRefreshTokenRow currentRefresh = stateLocks.lockCurrentRefresh(tokenHash);

        PasswordChangeSessionRow currentSession = stateLocks.requireCurrentSession(
                located, activeSessions, now);
        stateLocks.requireCurrentRefresh(located, currentRefresh, now);
        stateLocks.requireUsableDelivery(located, delivery, now);
        stateLocks.requireConsistentVersions(securityState, credential);
        credentialValidator.verifyCurrentPassword(command, credential);

        char[] normalizedNewPassword = command.newPasswordCopy();
        try {
            char[] policyApproved = passwordPolicy.normalizeNewPassword(normalizedNewPassword);
            try {
                String newPasswordPhc = credentialValidator.encodeNewPassword(
                        policyApproved, credential.passwordPhc());
                mutationWriter.persistMutation(
                        command,
                        located,
                        delivery,
                        securityState,
                        credential,
                        activeSessions,
                        currentSession,
                        newPasswordPhc,
                        now);
            } finally {
                Arrays.fill(policyApproved, '\0');
            }
        } finally {
            Arrays.fill(normalizedNewPassword, '\0');
        }
    }
}
