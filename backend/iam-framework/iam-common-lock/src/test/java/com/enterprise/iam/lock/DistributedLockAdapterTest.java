package com.enterprise.iam.lock;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributedLockAdapterTest {

    @Test
    void inMemoryLockEnforcesMutualExclusionExpiryAndOwnerRelease() {
        AtomicReference<Instant> current = new AtomicReference<>(Instant.parse("2026-12-10T00:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return current.get();
            }
        };

        InMemoryDistributedLockAdapter lock = new InMemoryDistributedLockAdapter(mutableClock);
        Optional<DistributedLockPort.LockHandle> first = lock.tryLock("iam:lock:test", Duration.ofSeconds(10));
        assertThat(first).isPresent();
        assertThat(lock.tryLock("iam:lock:test", Duration.ofSeconds(10))).isEmpty();

        // Advance past lease expiry so a second caller can take over safely
        current.set(current.get().plusSeconds(11));
        Optional<DistributedLockPort.LockHandle> second = lock.tryLock("iam:lock:test", Duration.ofSeconds(10));
        assertThat(second).isPresent();

        // Stale close by first owner must NOT release second owner's lock
        first.get().close();
        assertThat(lock.tryLock("iam:lock:test", Duration.ofSeconds(10))).isEmpty();

        // Proper close by second owner releases the lock
        second.get().close();
        AtomicInteger executions = new AtomicInteger();
        assertThat(lock.runWithLock("iam:lock:test", Duration.ofSeconds(10), executions::incrementAndGet)).isTrue();
        assertThat(executions.get()).isEqualTo(1);
    }

    @SuppressWarnings("unchecked")
    @Test
    void redisLockAcquiresReleasesWithLuaAndFailsClosedOnRedisError() {
        StringRedisTemplate template = Mockito.mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = Mockito.mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq("iam:lock:job"), anyString(), eq(Duration.ofSeconds(30)))).thenReturn(true);

        RedisDistributedLockAdapter adapter = new RedisDistributedLockAdapter(template);
        Optional<DistributedLockPort.LockHandle> handle = adapter.tryLock("iam:lock:job", Duration.ofSeconds(30));
        assertThat(handle).isPresent();
        handle.get().close();
        verify(template).execute(any(RedisScript.class), eq(List.of("iam:lock:job")), eq(handle.get().token()));

        when(valueOps.setIfAbsent(eq("iam:lock:fail"), anyString(), any()))
                .thenThrow(new IllegalStateException("redis down"));
        assertThat(adapter.tryLock("iam:lock:fail", Duration.ofSeconds(30))).isEmpty();
    }
}
