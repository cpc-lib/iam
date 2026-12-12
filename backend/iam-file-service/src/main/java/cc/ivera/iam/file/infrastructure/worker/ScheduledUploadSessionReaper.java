package cc.ivera.iam.file.infrastructure.worker;

import cc.ivera.iam.file.application.service.UploadSessionReaperUseCase;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Expires stale upload sessions, releases quota reservations, and purges aged terminal
 * upload sessions &amp; parts under {@link DistributedLockPort} protection (DEF-110).
 */
public final class ScheduledUploadSessionReaper {

    private static final Logger log = LoggerFactory.getLogger(ScheduledUploadSessionReaper.class);
    private static final String LOCK_KEY = "iam:lock:file:upload-reaper";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(2);
    private static final Duration DEFAULT_RETENTION = Duration.ofDays(30);

    private final UploadSessionReaperUseCase useCase;
    private final int batchSize;
    private final DistributedLockPort distributedLock;
    private final FilePersistenceMapper persistenceMapper;
    private final Clock clock;

    public ScheduledUploadSessionReaper(UploadSessionReaperUseCase useCase, int batchSize) {
        this(useCase, batchSize, null, null, Clock.systemUTC());
    }

    public ScheduledUploadSessionReaper(
            UploadSessionReaperUseCase useCase,
            int batchSize,
            DistributedLockPort distributedLock,
            FilePersistenceMapper persistenceMapper,
            Clock clock) {
        this.useCase = Objects.requireNonNull(useCase, "useCase must not be null");
        this.batchSize = batchSize;
        this.distributedLock = distributedLock;
        this.persistenceMapper = persistenceMapper;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Scheduled(
            fixedDelayString = "${iam.file.reaper.poll-interval:60s}",
            initialDelayString = "${iam.file.reaper.poll-interval:60s}")
    public void poll() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::runOnce);
            return;
        }
        runOnce();
    }

    private void runOnce() {
        try {
            int reaped = useCase.reapOnce(batchSize);
            int cleaned = 0;
            if (persistenceMapper != null) {
                Instant cutoff = clock.instant().minus(DEFAULT_RETENTION);
                int cleanupLimit = Math.max(1, Math.min(batchSize, 500));
                persistenceMapper.deleteUploadPartsForTerminalSessionsBefore(cutoff, cleanupLimit);
                cleaned = persistenceMapper.deleteTerminalUploadSessionsBefore(cutoff, cleanupLimit);
            }
            log.debug("upload session reaper tick expired {} sessions and purged {} aged terminal sessions",
                    reaped, cleaned);
        } catch (RuntimeException ex) {
            log.error("scheduled upload session reaper tick failed", ex);
        }
    }
}
