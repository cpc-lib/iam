package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Scheduled bounded retention cleanup task for aged {@code iam_refresh_token},
 * {@code iam_login_session}, and {@code iam_login_delivery} rows (DEF-112).
 */
public class ScheduledAuthHistoryCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledAuthHistoryCleanupTask.class);
    private static final String LOCK_KEY = "iam:lock:auth:history-cleanup";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final AuthPersistenceMapper mapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;
    private final int maxBatchesPerTick;
    private final DistributedLockPort distributedLockPort;

    public ScheduledAuthHistoryCleanupTask(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock,
            Duration retention,
            int batchSize,
            int maxBatchesPerTick,
            DistributedLockPort distributedLockPort) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.retention = (retention == null || retention.isNegative()) ? Duration.ofDays(30) : retention;
        this.batchSize = Math.max(1, Math.min(batchSize, 5_000));
        this.maxBatchesPerTick = Math.max(1, Math.min(maxBatchesPerTick, 50));
        this.distributedLockPort = distributedLockPort;
    }

    @Scheduled(fixedDelayString = "${iam.auth.history-cleanup.fixed-delay-ms:21600000}")
    public int purgeExpiredHistory() {
        if (distributedLockPort != null) {
            Optional<DistributedLockPort.LockHandle> lock = distributedLockPort.tryLock(LOCK_KEY, LOCK_LEASE);
            if (lock.isEmpty()) {
                return 0;
            }
            try (DistributedLockPort.LockHandle ignored = lock.get()) {
                return runBoundedPurge();
            }
        }
        return runBoundedPurge();
    }

    private int runBoundedPurge() {
        Instant cutoff = clock.instant().minus(retention);
        int tokens = purgeTable(cutoff, mapper::deleteExpiredRefreshTokensBefore);
        int sessions = purgeTable(cutoff, mapper::deleteExpiredLoginSessionsBefore)
                + purgeTable(cutoff, mapper::deleteExpiredActiveLoginSessionsBefore);
        int deliveries = purgeTable(cutoff, mapper::deleteTerminalLoginDeliveriesBefore);
        int total = tokens + sessions + deliveries;
        if (total > 0) {
            log.info("Purged aged auth history older than {}: tokens={}, sessions={}, deliveries={}",
                    cutoff, tokens, sessions, deliveries);
        }
        return total;
    }

    private int purgeTable(Instant cutoff, BiFunction<Instant, Integer, Integer> deleter) {
        int total = 0;
        for (int i = 0; i < maxBatchesPerTick; i++) {
            Integer deleted = transactionTemplate != null
                    ? transactionTemplate.execute(status -> deleter.apply(cutoff, batchSize))
                    : deleter.apply(cutoff, batchSize);
            int count = deleted == null ? 0 : deleted;
            total += count;
            if (count < batchSize) {
                break;
            }
        }
        return total;
    }
}
