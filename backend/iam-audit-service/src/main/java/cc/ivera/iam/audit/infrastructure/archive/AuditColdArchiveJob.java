package cc.ivera.iam.audit.infrastructure.archive;

import cc.ivera.iam.audit.application.command.AuditArchiveExportCommand;
import cc.ivera.iam.audit.application.port.out.AuditArchiveSweepPort;
import cc.ivera.iam.audit.application.service.AuditArchiveExportUseCase;
import cc.ivera.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import cc.ivera.iam.audit.domain.model.AuditArchiveWindowExceededException;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * Scheduled cold-archive sweep (spec §14.2 "超过指定保留期的历史日志自动压缩归档"):
 * exports, per tenant, the audit rows that have crossed the retention boundary.
 *
 * <p>Coverage is achieved with an overlapping window ({@code window-days} default 2,
 * retention boundary minus 1 day of overlap) so that a missed run leaves a
 * duplicate rather than a permanent gap — the export contract is explicitly
 * non-idempotent, so duplicates are tolerated while gaps are not.
 *
 * <p>Each tenant window is sliced into {@code slice-days} chunks so a single
 * oversized slice fails closed (logged and skipped) instead of aborting the sweep.
 */
public final class AuditColdArchiveJob {

    private static final Logger log = LoggerFactory.getLogger(AuditColdArchiveJob.class);

    private static final String LOCK_KEY = "iam:lock:audit:cold-archive";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(30);

    private final AuditArchiveSweepPort sweepPort;
    private final AuditArchiveExportUseCase exportUseCase;
    private final Clock clock;
    private final int retentionDays;
    private final int windowDays;
    private final int sliceDays;
    private final DistributedLockPort distributedLock;

    public AuditColdArchiveJob(
            AuditArchiveSweepPort sweepPort,
            AuditArchiveExportUseCase exportUseCase,
            Clock clock,
            int retentionDays,
            int windowDays,
            int sliceDays) {
        this(sweepPort, exportUseCase, clock, retentionDays, windowDays, sliceDays, null);
    }

    public AuditColdArchiveJob(
            AuditArchiveSweepPort sweepPort,
            AuditArchiveExportUseCase exportUseCase,
            Clock clock,
            int retentionDays,
            int windowDays,
            int sliceDays,
            DistributedLockPort distributedLock) {
        this.sweepPort = Objects.requireNonNull(sweepPort, "sweepPort must not be null");
        this.exportUseCase = Objects.requireNonNull(exportUseCase, "exportUseCase must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (retentionDays <= 0 || windowDays <= 0 || sliceDays <= 0) {
            throw new IllegalArgumentException("retentionDays, windowDays and sliceDays must be positive");
        }
        this.retentionDays = retentionDays;
        this.windowDays = windowDays;
        this.sliceDays = sliceDays;
        this.distributedLock = distributedLock;
    }

    @Scheduled(cron = "${iam.audit.archive.sweep.cron:0 0 3 * * ?}")
    public void scheduledRun() {
        if (distributedLock != null) {
            boolean executed = distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::executeAndLog);
            if (!executed) {
                log.debug("audit cold-archive sweep skipped: lock {} held by another instance", LOCK_KEY);
            }
            return;
        }
        executeAndLog();
    }

    private void executeAndLog() {
        SweepSummary summary = run();
        log.info("audit cold-archive sweep completed: tenants={}, archives={}, skipped={}",
                summary.tenantsScanned(), summary.archivesCreated(), summary.slicesSkipped());
    }

    public SweepSummary run() {
        Instant to = Instant.now(clock).minus(retentionDays, ChronoUnit.DAYS);
        Instant from = to.minus(windowDays, ChronoUnit.DAYS);

        List<Long> tenantIds = sweepPort.tenantIdsWithRowsBefore(to);
        int archives = 0;
        int skipped = 0;
        for (Long tenantId : tenantIds) {
            Instant cursor = from;
            while (cursor.isBefore(to)) {
                Instant end = cursor.plus(sliceDays, ChronoUnit.DAYS);
                if (end.isAfter(to)) {
                    end = to;
                }
                try {
                    exportUseCase.export(new AuditArchiveExportCommand(tenantId, cursor, end));
                    archives++;
                } catch (AuditArchiveWindowExceededException e) {
                    skipped++;
                    log.warn("audit cold-archive slice skipped (window too large): tenant={}, from={}, to={}",
                            tenantId, cursor, end);
                } catch (AuditArchiveNotConfiguredException e) {
                    log.warn("audit cold-archive sweep aborted: archive pipeline not configured");
                    return new SweepSummary(tenantIds.size(), archives, skipped);
                } catch (RuntimeException e) {
                    skipped++;
                    log.warn("audit cold-archive slice failed; continuing remaining slices: tenant={}, from={}, to={}, err={}",
                            tenantId, cursor, end, e.getMessage());
                }
                cursor = end;
            }
        }
        return new SweepSummary(tenantIds.size(), archives, skipped);
    }

    public record SweepSummary(int tenantsScanned, int archivesCreated, int slicesSkipped) {
    }
}
