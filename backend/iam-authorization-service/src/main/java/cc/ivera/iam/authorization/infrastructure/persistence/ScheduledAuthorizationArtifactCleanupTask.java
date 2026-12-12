package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationArtifactMapper;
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
import java.util.function.ToIntBiFunction;

/**
 * Periodically purges expired rows from {@code iam_data_predicate_artifact},
 * {@code iam_field_read_plan_artifact}, and {@code iam_field_write_plan_artifact}
 * in bounded batches under a distributed lock (DEF-095).
 */
public final class ScheduledAuthorizationArtifactCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledAuthorizationArtifactCleanupTask.class);
    private static final String LOCK_KEY = "iam:lock:authz:artifact-cleanup";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final AuthorizationArtifactMapper mapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;
    private final int maxBatchesPerTable;
    private final DistributedLockPort distributedLock;

    public ScheduledAuthorizationArtifactCleanupTask(
            AuthorizationArtifactMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock,
            int batchSize,
            int maxBatchesPerTable,
            DistributedLockPort distributedLock) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager must not be null"));
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.batchSize = Math.max(1, batchSize);
        this.maxBatchesPerTable = Math.max(1, maxBatchesPerTable);
        this.distributedLock = distributedLock;
    }

    @Scheduled(
            fixedDelayString = "${iam.authorization.artifact-cleanup.interval:15m}",
            initialDelayString = "${iam.authorization.artifact-cleanup.initial-delay:5m}")
    public void scheduledCleanup() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::purgeExpired);
            return;
        }
        purgeExpired();
    }

    public int purgeExpired() {
        Instant cutoff = clock.instant();
        int total = 0;
        total += drainTable(cutoff, mapper::deleteExpiredDataPredicateArtifacts);
        total += drainTable(cutoff, mapper::deleteExpiredFieldReadPlanArtifacts);
        total += drainTable(cutoff, mapper::deleteExpiredFieldWritePlanArtifacts);
        if (total > 0) {
            log.info("Purged {} expired authorization plan artifacts before {}", total, cutoff);
        }
        return total;
    }

    private int drainTable(Instant cutoff, ToIntBiFunction<Instant, Integer> deleter) {
        int deletedTotal = 0;
        for (int batch = 0; batch < maxBatchesPerTable; batch++) {
            Integer deleted = transactionTemplate.execute(status -> deleter.applyAsInt(cutoff, batchSize));
            int count = deleted == null ? 0 : deleted;
            deletedTotal += count;
            if (count < batchSize) {
                break;
            }
        }
        return deletedTotal;
    }
}
