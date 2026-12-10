package com.enterprise.iam.auth.infrastructure.persistence;

import com.enterprise.iam.auth.application.model.AuthenticationAttempt;
import com.enterprise.iam.auth.application.model.LoginFailureReason;
import com.enterprise.iam.auth.application.port.out.AuthenticationAttemptSink;
import com.enterprise.iam.auth.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Records authentication telemetry and enforces credential lockout: failures
 * within the configured window increment the counter, and reaching the
 * threshold writes {@code lock_until}; a successful login clears the state.
 * All state transitions are Fail-Closed at the credential repository.
 */
public final class JdbcAuthenticationAttemptSink implements AuthenticationAttemptSink {

    private static final Logger log = LoggerFactory.getLogger(JdbcAuthenticationAttemptSink.class);

    private final AuthPersistenceMapper mapper;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final int maxFailures;
    private final Duration failureWindow;
    private final Duration lockDuration;

    public JdbcAuthenticationAttemptSink(
            AuthPersistenceMapper mapper,
            PositiveIdGenerator idGenerator,
            Clock clock,
            int maxFailures,
            Duration failureWindow,
            Duration lockDuration) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        if (maxFailures <= 0) {
            throw new IllegalArgumentException("maxFailures must be positive");
        }
        this.maxFailures = maxFailures;
        this.failureWindow = Objects.requireNonNull(failureWindow);
        this.lockDuration = Objects.requireNonNull(lockDuration);
    }

    @Override
    public void record(AuthenticationAttempt attempt) {
        log.info(
                "authentication attempt successful={} tenantId={} userId={} failureReason={} requestId={}",
                attempt.successful(),
                attempt.tenantId(),
                attempt.userId(),
                attempt.failureReason(),
                attempt.requestId());

        if (attempt.tenantId() == null || attempt.userId() == null) {
            return;
        }
        Instant now = clock.instant();
        if (attempt.successful()) {
            mapper.resetLoginFailures(attempt.tenantId(), attempt.userId(), now);
            return;
        }
        if (attempt.failureReason() == LoginFailureReason.LOCKED_CREDENTIAL) {
            return;
        }
        mapper.insertSecurityStateIfAbsent(
                idGenerator.nextId(), attempt.tenantId(), attempt.userId(), now);
        mapper.recordLoginFailure(
                attempt.tenantId(),
                attempt.userId(),
                now,
                now.minus(failureWindow),
                maxFailures,
                now.plus(lockDuration));
    }
}
