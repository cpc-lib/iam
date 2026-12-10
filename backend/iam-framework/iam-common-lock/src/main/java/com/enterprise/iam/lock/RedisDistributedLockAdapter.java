package com.enterprise.iam.lock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Redis-backed {@link DistributedLockPort} using atomic {@code SET key token NX PX lease}
 * and owner-verified Lua compare-and-delete unlock (DEF-081).
 * Fails closed (returns {@link Optional#empty()}) when Redis is unreachable.
 */
public final class RedisDistributedLockAdapter implements DistributedLockPort {

    private static final Logger log = LoggerFactory.getLogger(RedisDistributedLockAdapter.class);
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;

    public RedisDistributedLockAdapter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
    }

    @Override
    public Optional<LockHandle> tryLock(String lockKey, Duration leaseTime) {
        if (lockKey == null || lockKey.isBlank()) {
            throw new IllegalArgumentException("lockKey must not be blank");
        }
        if (leaseTime == null || leaseTime.isZero() || leaseTime.isNegative()) {
            throw new IllegalArgumentException("leaseTime must be positive");
        }
        String token = UUID.randomUUID().toString();
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(lockKey, token, leaseTime);
            if (Boolean.TRUE.equals(acquired)) {
                return Optional.of(new RedisLockHandle(lockKey, token));
            }
            return Optional.empty();
        } catch (RuntimeException ex) {
            log.warn("Redis distributed lock acquisition failed (fail-closed): key={}, error={}",
                    lockKey, ex.getMessage());
            return Optional.empty();
        }
    }

    private final class RedisLockHandle implements LockHandle {
        private final String key;
        private final String token;

        private RedisLockHandle(String key, String token) {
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
            try {
                redisTemplate.execute(UNLOCK_SCRIPT, List.of(key), token);
            } catch (RuntimeException ex) {
                log.warn("Redis distributed lock release failed: key={}, error={}", key, ex.getMessage());
            }
        }
    }
}
