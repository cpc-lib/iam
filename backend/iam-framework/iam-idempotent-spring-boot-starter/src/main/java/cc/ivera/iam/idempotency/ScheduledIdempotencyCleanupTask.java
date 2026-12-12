package cc.ivera.iam.idempotency;

import cc.ivera.iam.idempotency.mapper.IdempotencyPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Periodically purges expired rows from {@code iam_idempotency_record} in bounded batches
 * using {@code idx_idempotency_expires}, preventing unbounded LONGBLOB table growth (DEF-095).
 */
public final class ScheduledIdempotencyCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledIdempotencyCleanupTask.class);
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final IdempotencyPersistenceMapper mapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;
    private final int maxBatchesPerTick;
    private final DistributedLockPort distributedLock;
    private final String lockKey;

    public ScheduledIdempotencyCleanupTask(
            IdempotencyPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock,
            int batchSize,
            int maxBatchesPerTick,
            DistributedLockPort distributedLock,
            String serviceName) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager must not be null"));
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.batchSize = Math.max(1, batchSize);
        this.maxBatchesPerTick = Math.max(1, maxBatchesPerTick);
        this.distributedLock = distributedLock;
        String resolvedService = (serviceName == null || serviceName.isBlank()) ? "default" : serviceName.trim();
        this.lockKey = "iam:lock:idempotency:cleanup:" + resolvedService;
    }

    @Scheduled(
            fixedDelayString = "${iam.idempotency.cleanup-interval:15m}",
            initialDelayString = "${iam.idempotency.cleanup-initial-delay:5m}")
    public void scheduledCleanup() {
        if (distributedLock != null) {
            distributedLock.runWithLock(lockKey, LOCK_LEASE, this::purgeExpired);
            return;
        }
        purgeExpired();
    }

    public int purgeExpired() {
        Instant cutoff = clock.instant();
        int totalDeleted = 0;
        for (int batch = 0; batch < maxBatchesPerTick; batch++) {
            Integer deleted = transactionTemplate.execute(
                    status -> mapper.deleteExpiredBefore(cutoff, batchSize));
            int count = deleted == null ? 0 : deleted;
            totalDeleted += count;
            if (count < batchSize) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("Purged {} expired idempotency records before {}", totalDeleted, cutoff);
        }
        return totalDeleted;
    }
}
