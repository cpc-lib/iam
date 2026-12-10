package com.enterprise.iam.lock;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Single-JVM in-memory {@link DistributedLockPort} fallback for dev/unit tests when Redis is absent.
 */
public final class InMemoryDistributedLockAdapter implements DistributedLockPort {

    private record Lease(String token, Instant expiresAt) {
    }

    private final ConcurrentMap<String, Lease> leases = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryDistributedLockAdapter() {
        this(Clock.systemUTC());
    }

    public InMemoryDistributedLockAdapter(Clock clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public Optional<LockHandle> tryLock(String lockKey, Duration leaseTime) {
        validate(lockKey, leaseTime);
        Instant now = clock.instant();
        String token = UUID.randomUUID().toString();
        Lease fresh = new Lease(token, now.plus(leaseTime));
        while (true) {
            Lease existing = leases.putIfAbsent(lockKey, fresh);
            if (existing == null) {
                return Optional.of(new Handle(lockKey, token));
            }
            if (!existing.expiresAt().isAfter(now)) {
                if (leases.replace(lockKey, existing, fresh)) {
                    return Optional.of(new Handle(lockKey, token));
                }
                continue;
            }
            return Optional.empty();
        }
    }

    private static void validate(String lockKey, Duration leaseTime) {
        if (lockKey == null || lockKey.isBlank()) {
            throw new IllegalArgumentException("lockKey must not be blank");
        }
        if (leaseTime == null || leaseTime.isZero() || leaseTime.isNegative()) {
            throw new IllegalArgumentException("leaseTime must be positive");
        }
    }

    private final class Handle implements LockHandle {
        private final String key;
        private final String token;

        private Handle(String key, String token) {
            this.key = key;
            this.token = token;
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public String token() {
            return token;
        }

        @Override
        public void close() {
            leases.computeIfPresent(key, (k, lease) -> lease.token().equals(token) ? null : lease);
        }
    }
}
