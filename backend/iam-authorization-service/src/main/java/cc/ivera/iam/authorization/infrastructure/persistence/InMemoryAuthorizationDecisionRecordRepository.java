package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import cc.ivera.iam.authorization.domain.model.AuthorizationResult;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Bounded, TTL-evicting in-memory store for recent authorization decision explanations (DEF-085).
 * Prevents unbounded JVM heap growth under sustained QPS.
 */
public final class InMemoryAuthorizationDecisionRecordRepository
        implements AuthorizationDecisionRecordRepository {

    public static final int DEFAULT_MAX_ENTRIES = 50_000;
    public static final Duration DEFAULT_TTL = Duration.ofHours(1);

    private record StoredDecision(long tenantId, AuthorizationResult result, Instant expiresAt) {
        boolean isExpired(Instant now) {
            return !expiresAt.isAfter(now);
        }
    }

    private final int maxEntries;
    private final Duration ttl;
    private final Clock clock;
    private final ConcurrentHashMap<Long, StoredDecision> store = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Long> insertionOrder = new ConcurrentLinkedQueue<>();

    public InMemoryAuthorizationDecisionRecordRepository() {
        this(DEFAULT_MAX_ENTRIES, DEFAULT_TTL, Clock.systemUTC());
    }

    public InMemoryAuthorizationDecisionRecordRepository(int maxEntries, Duration ttl, Clock clock) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive");
        }
        this.maxEntries = maxEntries;
        this.ttl = Objects.requireNonNull(ttl, "ttl must not be null");
        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public Optional<AuthorizationResult> findById(long decisionId) {
        StoredDecision stored = getLive(decisionId);
        return stored == null ? Optional.empty() : Optional.of(stored.result());
    }

    @Override
    public Optional<AuthorizationResult> findByTenantAndId(long tenantId, long decisionId) {
        if (tenantId <= 0) {
            return Optional.empty();
        }
        StoredDecision stored = getLive(decisionId);
        if (stored == null || stored.tenantId() != tenantId) {
            return Optional.empty();
        }
        return Optional.of(stored.result());
    }

    @Override
    public void record(AuthorizationResult result) {
        record(0L, result);
    }

    @Override
    public void record(long tenantId, AuthorizationResult result) {
        Instant now = clock.instant();
        drainExpiredHead(now);
        evictIfNeeded(now);
        long decisionId = result.decisionId();
        StoredDecision previous = store.put(decisionId, new StoredDecision(tenantId, result, now.plus(ttl)));
        if (previous == null) {
            insertionOrder.offer(decisionId);
        }
        evictOverflow();
    }

    int size() {
        return store.size();
    }

    int queueSize() {
        return insertionOrder.size();
    }

    private StoredDecision getLive(long decisionId) {
        StoredDecision stored = store.get(decisionId);
        if (stored == null) {
            return null;
        }
        if (stored.isExpired(clock.instant())) {
            store.remove(decisionId, stored);
            return null;
        }
        return stored;
    }

    /**
     * Amortized O(expired) head drain so {@code insertionOrder} never leaks unboundedly
     * under steady traffic below {@code maxEntries} (DEF-109).
     */
    private void drainExpiredHead(Instant now) {
        while (true) {
            Long headId = insertionOrder.peek();
            if (headId == null) {
                break;
            }
            StoredDecision stored = store.get(headId);
            if (stored == null) {
                insertionOrder.poll();
            } else if (stored.isExpired(now)) {
                insertionOrder.poll();
                store.remove(headId, stored);
            } else {
                break;
            }
        }
    }

    private void evictIfNeeded(Instant now) {
        if (store.size() < maxEntries) {
            return;
        }
        store.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
        drainExpiredHead(now);
    }

    private void evictOverflow() {
        while (store.size() > maxEntries) {
            Long oldest = insertionOrder.poll();
            if (oldest == null) {
                break;
            }
            store.remove(oldest);
        }
    }
}
