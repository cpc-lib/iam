package cc.ivera.iam.file.infrastructure.worker;

import cc.ivera.iam.file.application.model.RetryClaimResult;
import cc.ivera.iam.file.application.service.FileScanningUseCase;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.Objects;

/**
 * In-process scan poller (SPEC 35 §9/§16). Each tick claims pending and due retry files;
 * any exception is logged so a failed tick can never kill the scheduler.
 */
public final class ScheduledFileScanPoller {

    private static final Logger log = LoggerFactory.getLogger(ScheduledFileScanPoller.class);
    private static final String LOCK_KEY = "iam:lock:file:scan-poller";
    private static final Duration LOCK_LEASE = Duration.ofSeconds(30);

    private final FileScanningUseCase useCase;
    private final int batchSize;
    private final DistributedLockPort distributedLock;

    public ScheduledFileScanPoller(FileScanningUseCase useCase, int batchSize) {
        this(useCase, batchSize, null);
    }

    public ScheduledFileScanPoller(
            FileScanningUseCase useCase, int batchSize, DistributedLockPort distributedLock) {
        this.useCase = Objects.requireNonNull(useCase, "useCase must not be null");
        this.batchSize = batchSize;
        this.distributedLock = distributedLock;
    }

    @Scheduled(
            fixedDelayString = "${iam.file.scan.poll-interval:5s}",
            initialDelayString = "${iam.file.scan.poll-interval:5s}")
    public void poll() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::runOnce);
            return;
        }
        runOnce();
    }

    private void runOnce() {
        try {
            int pending = useCase.processPending(batchSize);
            RetryClaimResult retry = useCase.processRetries(batchSize);
            log.debug("file scan tick processed {} pending and {} retry files ({} exhausted)",
                    pending, retry.claimed().size(), retry.exhaustedCount());
        } catch (RuntimeException ex) {
            log.error("scheduled file scan tick failed", ex);
        }
    }
}
