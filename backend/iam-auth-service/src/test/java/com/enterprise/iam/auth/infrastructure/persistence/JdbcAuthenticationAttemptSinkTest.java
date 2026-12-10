package com.enterprise.iam.auth.infrastructure.persistence;

import com.enterprise.iam.auth.application.model.AuthenticationAttempt;
import com.enterprise.iam.auth.application.model.LoginFailureReason;
import com.enterprise.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class JdbcAuthenticationAttemptSinkTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private static final long TENANT = 10L;
    private static final long USER = 20L;

    private final AuthPersistenceMapper mapper = mock(AuthPersistenceMapper.class);
    private final JdbcAuthenticationAttemptSink sink = new JdbcAuthenticationAttemptSink(
            mapper,
            () -> 77L,
            Clock.fixed(NOW, ZoneOffset.UTC),
            3,
            Duration.ofMinutes(15),
            Duration.ofMinutes(15));

    @Test
    void successfulLoginClearsFailureState() {
        sink.record(new AuthenticationAttempt(true, TENANT, USER, null, "request-0001"));

        verify(mapper).resetLoginFailures(TENANT, USER, NOW);
        verify(mapper, never()).recordLoginFailure(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void credentialFailureIncrementsCounterAndSetsLockAtThreshold() {
        sink.record(new AuthenticationAttempt(
                false, TENANT, USER, LoginFailureReason.WRONG_PASSWORD, "request-0002"));

        verify(mapper).insertSecurityStateIfAbsent(77L, TENANT, USER, NOW);
        verify(mapper).recordLoginFailure(
                TENANT,
                USER,
                NOW,
                NOW.minus(Duration.ofMinutes(15)),
                3,
                NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void lockedCredentialIsNotCountedAgain() {
        sink.record(new AuthenticationAttempt(
                false, TENANT, USER, LoginFailureReason.LOCKED_CREDENTIAL, "request-0003"));

        verifyNoInteractions(mapper);
    }

    @Test
    void unknownIdentityDoesNotTouchSecurityState() {
        sink.record(new AuthenticationAttempt(
                false, null, null, LoginFailureReason.UNKNOWN_IDENTITY, "request-0004"));

        verifyNoInteractions(mapper);
    }
}
