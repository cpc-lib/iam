package cc.ivera.iam.audit.infrastructure.archive;

import cc.ivera.iam.audit.application.service.PurgeExpiredAuditLogsUseCase;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.Objects;

/**
 * Scheduled per-tenant retention purge (spec §14.2.7). Runs under a distributed
 * lock when one is available so only one instance purges at a time; tenants
 * without a retention policy are never touched.
 */
public final class AuditRetentionPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(AuditRetentionPurgeJob.class);

    private static final String LOCK_KEY = "iam:lock:audit:retention-purge";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(30);

    private final PurgeExpiredAuditLogsUseCase purgeUseCase;
    private final DistributedLockPort distributedLock;

    public AuditRetentionPurgeJob(PurgeExpiredAuditLogsUseCase purgeUseCase) {
        this(purgeUseCase, null);
    }

    public AuditRetentionPurgeJob(
            PurgeExpiredAuditLogsUseCase purgeUseCase,
            DistributedLockPort distributedLock) {
        this.purgeUseCase = Objects.requireNonNull(purgeUseCase, "purgeUseCase must not be null");
        this.distributedLock = distributedLock;
    }

    @Scheduled(cron = "${iam.audit.purge.cron:0 30 3 * * ?}")
    public void scheduledRun() {
        if (distributedLock != null) {
            boolean executed = distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::executeAndLog);
            if (!executed) {
                log.debug("audit retention purge skipped: lock {} held by another instance", LOCK_KEY);
            }
            return;
        }
        executeAndLog();
    }

    private void executeAndLog() {
        long deletedRows = purgeUseCase.purge();
        log.info("audit retention purge completed: deletedRows={}", deletedRows);
    }
}
