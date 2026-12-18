package cc.ivera.iam.common.web.client;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DEF-170 ②: Verifies Fail-Closed circuit breaker, concurrency bulkhead, and scoped tenant derivation.
 */
class InterServiceResilienceGuardTest {

    @Test
    void circuitBreakerOpensAfterThresholdRejectsFailClosedAndRecoversAfterCooldown() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-16T03:00:00Z"));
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
                return now.get();
            }
        };

        InterServiceResilienceGuard guard = new InterServiceResilienceGuard(
                "iam-authorization-service", 2, Duration.ofSeconds(10), 4, mutableClock);

        assertThatThrownBy(() -> guard.execute(() -> {
            throw new IllegalStateException("timeout 1");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(guard.currentState()).isEqualTo(InterServiceResilienceGuard.State.CLOSED);

        assertThatThrownBy(() -> guard.execute(() -> {
            throw new IllegalStateException("timeout 2");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(guard.currentState()).isEqualTo(InterServiceResilienceGuard.State.OPEN);

        // Immediately fails fast (Fail-Closed) while OPEN
        assertThatThrownBy(() -> guard.execute(() -> "should-not-run"))
                .isInstanceOf(InterServiceResilienceGuard.ResilienceRejectedException.class)
                .satisfies(ex -> assertThat(((InterServiceResilienceGuard.ResilienceRejectedException) ex).errorCode())
                        .isEqualTo("IAM_DEPENDENCY_CIRCUIT_OPEN"));

        // After cool-down elapses, transitions HALF_OPEN -> CLOSED on successful probe
        now.set(now.get().plusSeconds(11));
        assertThat(guard.currentState()).isEqualTo(InterServiceResilienceGuard.State.HALF_OPEN);
        assertThat(guard.execute(() -> "recovered")).isEqualTo("recovered");
        assertThat(guard.currentState()).isEqualTo(InterServiceResilienceGuard.State.CLOSED);
    }

    @Test
    void bulkheadRejectsExcessConcurrentCallsFailClosed() throws Exception {
        InterServiceResilienceGuard guard = new InterServiceResilienceGuard(
                "iam-auth-service", 5, Duration.ofSeconds(10), 1, Clock.systemUTC());
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService exec = Executors.newSingleThreadExecutor();
        try {
            var future = exec.submit(() -> guard.execute(() -> {
                entered.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                return "ok";
            }));
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> guard.execute(() -> "second"))
                    .isInstanceOf(InterServiceResilienceGuard.ResilienceRejectedException.class)
                    .satisfies(ex -> assertThat(((InterServiceResilienceGuard.ResilienceRejectedException) ex).errorCode())
                            .isEqualTo("IAM_DEPENDENCY_BULKHEAD_FULL"));

            release.countDown();
            assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo("ok");
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void resolvesTenantIdForAllInternalAuthorizationTenantPaths() {
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost:8084/internal/v1/authorization/tenants/20001/sync-entitlement"), null))
                .isEqualTo(20001L);
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost:8084/internal/v1/authorization/tenants/20002/catalog/register"), null))
                .isEqualTo(20002L);
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost:8084/internal/v1/authorization/tenants/20003/permission-version-bump"), null))
                .isEqualTo(20003L);
    }
}
