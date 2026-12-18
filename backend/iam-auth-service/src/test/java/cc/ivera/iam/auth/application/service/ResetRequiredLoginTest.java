package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.auth.application.command.LoginCommand;
import cc.ivera.iam.auth.application.model.IssuedLoginSession;
import cc.ivera.iam.auth.application.model.LoginResult;
import cc.ivera.iam.auth.application.model.SensitiveRefreshToken;
import cc.ivera.iam.auth.application.port.out.AuthenticationAttemptSink;
import cc.ivera.iam.auth.application.port.out.CredentialRepository;
import cc.ivera.iam.auth.application.port.out.LoginIdentityDirectory;
import cc.ivera.iam.auth.application.port.out.LoginSessionIssuer;
import cc.ivera.iam.auth.application.port.out.PasswordVerifier;
import cc.ivera.iam.auth.domain.exception.PasswordChangeRejectedException;
import cc.ivera.iam.auth.domain.model.CredentialSnapshot;
import cc.ivera.iam.auth.domain.model.IdentityType;
import cc.ivera.iam.auth.domain.model.ResolvedLoginIdentity;
import cc.ivera.iam.auth.infrastructure.persistence.PasswordChangeStateLocks;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.LockedCredentialRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.StoredRefreshTokenRow;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

/**
 * Verifies DEF-173 ④ RESET_REQUIRED mandatory password change signaling on login
 * and acceptance during self-service password change.
 */
class ResetRequiredLoginTest {

    private static final Instant NOW = Instant.parse("2026-12-16T00:00:00Z");

    @Test
    void loginSetsPasswordResetRequiredFlagWhenCredentialIsResetRequired() {
        LoginIdentityDirectory directory = (tenantCode, type, key) ->
                Optional.of(new ResolvedLoginIdentity(1001L, 2001L, true));
        CredentialRepository credentials = new CredentialRepository() {
            @Override
            public Optional<CredentialSnapshot> findByTenantAndUser(long tenantId, long userId) {
                return Optional.of(new CredentialSnapshot(1001L, 2001L, "$argon2id$reset", true, true, null));
            }

            @Override
            public void performEnumerationResistantDummyLookup(String tenantCode) {
            }
        };
        PasswordVerifier verifier = new PasswordVerifier() {
            @Override
            public boolean verify(char[] rawPassword, String passwordPhc) {
                return true;
            }

            @Override
            public boolean verifyAgainstDummy(char[] rawPassword) {
                return false;
            }
        };
        LoginSessionIssuer issuer = (identity, requestId) -> new IssuedLoginSession(
                "jwt-token",
                300L,
                new SensitiveRefreshToken("refresh-token-value-1234567890abcdef".toCharArray()),
                3600L,
                3001L,
                identity.userId(),
                identity.tenantId());
        AuthenticationAttemptSink sink = attempt -> {
        };

        AuthenticateLoginUseCase useCase = new AuthenticateLoginUseCase(
                directory, credentials, verifier, issuer, sink, Clock.fixed(NOW, ZoneOffset.UTC));

        LoginResult result = useCase.authenticate(new LoginCommand(
                "acme", IdentityType.USERNAME, "alice", "TempPass123!".toCharArray(), "req-reset-01"));

        assertThat(result.authenticated()).isTrue();
        assertThat(result.passwordResetRequired()).isTrue();
    }

    @Test
    void passwordChangeStateLocksAcceptsResetRequiredAndRejectsDisabled() {
        AuthPersistenceMapper mapper = Mockito.mock(AuthPersistenceMapper.class);
        PasswordChangeStateLocks locks = new PasswordChangeStateLocks(mapper);
        StoredRefreshTokenRow token = new StoredRefreshTokenRow(
                1L, 1001L, 2001L, 3001L, 4001L, "ACTIVE", NOW.plusSeconds(3600));

        when(mapper.findCredentialForUpdate(1001L, 2001L))
                .thenReturn(List.of(new LockedCredentialRow("$argon2id$hash", 2L, "RESET_REQUIRED")));
        LockedCredentialRow locked = locks.lockCredential(token);
        assertThat(locked.status()).isEqualTo("RESET_REQUIRED");

        when(mapper.findCredentialForUpdate(anyLong(), anyLong()))
                .thenReturn(List.of(new LockedCredentialRow("$argon2id$hash", 2L, "DISABLED")));
        assertThatThrownBy(() -> locks.lockCredential(token))
                .isInstanceOf(PasswordChangeRejectedException.class);
    }
}
