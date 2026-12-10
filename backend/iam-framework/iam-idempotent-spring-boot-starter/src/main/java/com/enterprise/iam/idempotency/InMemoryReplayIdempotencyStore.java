package com.enterprise.iam.idempotency;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单节点内存实现（ConcurrentHashMap，原子 claim）。重启丢失重放缓存，
 * 届时同 key 重试得到 409 IN_FLIGHT 而非重复执行业务 —— 仍然安全。
 */
public final class InMemoryReplayIdempotencyStore implements ReplayIdempotencyStore {

    public static final int DEFAULT_MAX_ENTRIES = 10_000;

    private record Entry(String requestHash, Instant expiresAt, CachedHttpResponse response) {
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();
    private final Duration ttl;
    private final int maxEntries;

    public InMemoryReplayIdempotencyStore(Duration ttl) {
        this(ttl, DEFAULT_MAX_ENTRIES);
    }

    public InMemoryReplayIdempotencyStore(Duration ttl, int maxEntries) {
        this.ttl = ttl;
        this.maxEntries = Math.max(128, maxEntries);
    }

    private static String mapKey(long tenantId, String key) {
        return tenantId + ":" + key;
    }

    @Override
    public ClaimOutcome claim(long tenantId, String key, String requestHash, Instant now) {
        evictIfNeeded(now);
        String mapKey = mapKey(tenantId, key);
        while (true) {
            Entry fresh = new Entry(requestHash, now.plus(ttl), null);
            Entry existing = store.putIfAbsent(mapKey, fresh);
            if (existing == null) {
                return new ClaimOutcome.New();
            }
            if (!existing.expiresAt().isAfter(now)) {
                // 过期：抢到删除权则重建，否则重读最新条目
                store.remove(mapKey, existing);
                continue;
            }
            if (!existing.requestHash().equals(requestHash)) {
                return new ClaimOutcome.DifferentBody();
            }
            return existing.response() == null
                    ? new ClaimOutcome.InFlight()
                    : new ClaimOutcome.Replay(existing.response());
        }
    }

    private void evictIfNeeded(Instant now) {
        if (store.size() < maxEntries) {
            return;
        }
        store.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
        if (store.size() >= maxEntries) {
            int excess = store.size() - (maxEntries * 3 / 4);
            var it = store.entrySet().iterator();
            while (excess > 0 && it.hasNext()) {
                Map.Entry<String, Entry> entry = it.next();
                if (entry.getValue().response() != null) {
                    it.remove();
                    excess--;
                }
            }
        }
    }

    @Override
    public void commit(long tenantId, String key, CachedHttpResponse response, Instant now) {
        store.computeIfPresent(mapKey(tenantId, key), (k, e) ->
                new Entry(e.requestHash(), e.expiresAt(), response));
    }

    @Override
    public void release(long tenantId, String key) {
        store.remove(mapKey(tenantId, key));
    }
}
