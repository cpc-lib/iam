package cc.ivera.iam.audit.infrastructure.purge;

import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Bounds the dead-letter ledger: only resolved records (replayed/discarded) are purged
 * after the retention window, so pending evidence is never deleted automatically.
 */
public final class ScheduledDeadLetterCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledDeadLetterCleanupTask.class);
    private static final int MAX_BATCHES_PER_RUN = 10;

    private final DeadLetterRepository repository;
    private final Clock clock;
    private final int retentionDays;
    private final int batchSize;

    public ScheduledDeadLetterCleanupTask(
            DeadLetterRepository repository,
            Clock clock,
            int retentionDays,
            int batchSize) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
        if (retentionDays < 1) {
            throw new IllegalArgumentException("retentionDays must be positive");
        }
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("batchSize must be 1..1000");
        }
        this.retentionDays = retentionDays;
        this.batchSize = batchSize;
    }

    @Scheduled(cron = "${iam.mq.dead-letter.cleanup-cron:0 30 2 * * ?}")
    public void purgeResolved() {
        purgeResolvedAt(clock.instant().minus(Duration.ofDays(retentionDays)));
    }

    /** Purges resolved records older than {@code cutoff}; returns the removed row count. */
    public int purgeResolvedAt(Instant cutoff) {
        int removed = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            int deleted = repository.deleteResolvedBefore(cutoff, batchSize);
            removed += deleted;
            if (deleted < batchSize) {
                break;
            }
        }
        if (removed > 0) {
            log.info("purged {} resolved dead letters older than {}", removed, cutoff);
        }
        return removed;
    }
}
