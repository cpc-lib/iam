package cc.ivera.iam.file.infrastructure.worker;

import cc.ivera.iam.file.application.service.QuotaReconcileUseCase;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.Objects;

/**
 * Recomputes tenant used/reserved quota bytes and writes drift-only corrections.
 * Guarded by {@link DistributedLockPort} in multi-replica deployments (DEF-085).
 */
public final class ScheduledQuotaReconciler {

    private static final Logger log = LoggerFactory.getLogger(ScheduledQuotaReconciler.class);
    private static final String LOCK_KEY = "iam:lock:file:quota-reconcile";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(4);

    private final QuotaReconcileUseCase useCase;
    private final DistributedLockPort distributedLock;

    public ScheduledQuotaReconciler(QuotaReconcileUseCase useCase) {
        this(useCase, null);
    }

    public ScheduledQuotaReconciler(QuotaReconcileUseCase useCase, DistributedLockPort distributedLock) {
        this.useCase = Objects.requireNonNull(useCase, "useCase must not be null");
        this.distributedLock = distributedLock;
    }

    @Scheduled(
            fixedDelayString = "${iam.file.quota-reconcile.poll-interval:5m}",
            initialDelayString = "${iam.file.quota-reconcile.poll-interval:5m}")
    public void poll() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::runOnce);
            return;
        }
        runOnce();
    }

    private void runOnce() {
        try {
            int adjusted = useCase.reconcileOnce();
            log.debug("quota reconcile tick corrected {} tenant rows", adjusted);
        } catch (RuntimeException ex) {
            log.error("scheduled quota reconcile tick failed", ex);
        }
    }
}
