package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.domain.model.AuthorizationDecision;
import cc.ivera.iam.authorization.domain.model.AuthorizationReason;
import cc.ivera.iam.authorization.domain.model.AuthorizationResult;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies bounded capacity and TTL expiration in {@link InMemoryAuthorizationDecisionRecordRepository} (DEF-085).
 */
class InMemoryAuthorizationDecisionRecordRepositoryTest {

    @Test
    void evictsOldestEntriesBeyondCapacityAndExpiresStaleDecisions() {
        AtomicReference<Instant> current = new AtomicReference<>(Instant.parse("2026-12-10T12:00:00Z"));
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

        InMemoryAuthorizationDecisionRecordRepository repo =
                new InMemoryAuthorizationDecisionRecordRepository(3, Duration.ofMinutes(10), mutableClock);

        repo.record(1001L, result(1L, current.get()));
        repo.record(1001L, result(2L, current.get()));
        repo.record(1001L, result(3L, current.get()));
        repo.record(1001L, result(4L, current.get()));

        assertThat(repo.size()).isLessThanOrEqualTo(3);
        assertThat(repo.findByTenantAndId(1001L, 1L)).isEmpty();
        assertThat(repo.findByTenantAndId(1001L, 4L)).isPresent();
        assertThat(repo.findByTenantAndId(2002L, 4L)).isEmpty();

        current.set(current.get().plus(Duration.ofMinutes(11)));
        assertThat(repo.findByTenantAndId(1001L, 4L)).isEmpty();
        // Recording a fresh entry after TTL expiry drains expired queue entries (DEF-109)
        repo.record(1001L, result(5L, current.get()));
        assertThat(repo.size()).isEqualTo(1);
        assertThat(repo.queueSize()).isEqualTo(1);
    }

    private static AuthorizationResult result(long decisionId, Instant evaluatedAt) {
        return new AuthorizationResult(
                AuthorizationDecision.ALLOW,
                AuthorizationReason.GRANT_ALLOW,
                decisionId,
                1L,
                List.of(),
                Map.of(),
                evaluatedAt);
    }
}
