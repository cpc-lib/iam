package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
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
 * Periodically purges expired WebAuthn ceremony challenges from {@code iam_webauthn_challenge}
 * in bounded batches under a distributed lock (DEF-095).
 */
public final class ScheduledWebAuthnChallengeCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledWebAuthnChallengeCleanupTask.class);
    private static final String LOCK_KEY = "iam:lock:auth:webauthn-challenge-cleanup";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final AuthPersistenceMapper mapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;
    private final int maxBatchesPerTick;
    private final DistributedLockPort distributedLock;

    public ScheduledWebAuthnChallengeCleanupTask(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock clock,
            int batchSize,
            int maxBatchesPerTick,
            DistributedLockPort distributedLock) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager must not be null"));
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.batchSize = Math.max(1, batchSize);
        this.maxBatchesPerTick = Math.max(1, maxBatchesPerTick);
        this.distributedLock = distributedLock;
    }

    @Scheduled(
            fixedDelayString = "${iam.auth.webauthn.challenge-cleanup.interval:15m}",
            initialDelayString = "${iam.auth.webauthn.challenge-cleanup.initial-delay:5m}")
    public void scheduledCleanup() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::purgeExpired);
            return;
        }
        purgeExpired();
    }

    public int purgeExpired() {
        Instant cutoff = clock.instant();
        int totalDeleted = 0;
        for (int batch = 0; batch < maxBatchesPerTick; batch++) {
            Integer deleted = transactionTemplate.execute(
                    status -> mapper.deleteExpiredWebAuthnChallenges(cutoff, batchSize));
            int count = deleted == null ? 0 : deleted;
            totalDeleted += count;
            if (count < batchSize) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("Purged {} expired WebAuthn challenges before {}", totalDeleted, cutoff);
        }
        return totalDeleted;
    }
}
