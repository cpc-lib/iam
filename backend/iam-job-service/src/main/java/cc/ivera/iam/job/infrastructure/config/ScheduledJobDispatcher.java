package cc.ivera.iam.job.infrastructure.config;

import cc.ivera.iam.job.application.port.out.JobDefinitionRepository;
import cc.ivera.iam.job.application.port.out.JobExecutionLogRepository;
import cc.ivera.iam.job.application.service.TriggerJobUseCase;
import cc.ivera.iam.job.domain.model.JobDefinition;
import cc.ivera.iam.job.domain.model.JobExecutionLog;
import cc.ivera.iam.job.domain.model.JobStatus;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cron-driven dispatcher that evaluates {@code iam_job_definition.cron_expr} on ACTIVE
 * jobs and triggers due executions via {@link TriggerJobUseCase} (DEF-079).
 */
public final class ScheduledJobDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobDispatcher.class);

    private static final String LOCK_KEY = "iam:lock:job:dispatcher";
    private static final Duration LOCK_LEASE = Duration.ofSeconds(55);

    private final JobDefinitionRepository jobDefinitionRepository;
    private final TriggerJobUseCase triggerJobUseCase;
    private final Clock clock;
    private final DistributedLockPort distributedLock;
    private final JobExecutionLogRepository executionLogRepository;
    private final Map<String, Instant> lastTriggeredAt = new ConcurrentHashMap<>();

    public ScheduledJobDispatcher(
            JobDefinitionRepository jobDefinitionRepository,
            TriggerJobUseCase triggerJobUseCase,
            Clock clock) {
        this(jobDefinitionRepository, triggerJobUseCase, clock, null, null);
    }

    public ScheduledJobDispatcher(
            JobDefinitionRepository jobDefinitionRepository,
            TriggerJobUseCase triggerJobUseCase,
            Clock clock,
            DistributedLockPort distributedLock) {
        this(jobDefinitionRepository, triggerJobUseCase, clock, distributedLock, null);
    }

    public ScheduledJobDispatcher(
            JobDefinitionRepository jobDefinitionRepository,
            TriggerJobUseCase triggerJobUseCase,
            Clock clock,
            DistributedLockPort distributedLock,
            JobExecutionLogRepository executionLogRepository) {
        this.jobDefinitionRepository = Objects.requireNonNull(jobDefinitionRepository);
        this.triggerJobUseCase = Objects.requireNonNull(triggerJobUseCase);
        this.clock = Objects.requireNonNull(clock);
        this.distributedLock = distributedLock;
        this.executionLogRepository = executionLogRepository;
    }

    @Scheduled(fixedDelayString = "${iam.job.scheduler.poll-interval-ms:60000}")
    public void pollAndDispatchDueJobs() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::dispatchDueJobs);
            return;
        }
        dispatchDueJobs();
    }

    public int dispatchDueJobs() {
        Instant now = clock.instant();
        List<JobDefinition> jobs = jobDefinitionRepository.findAll();
        int triggered = 0;
        for (JobDefinition job : jobs) {
            if (job.getStatus() != JobStatus.ACTIVE) {
                continue;
            }
            if (!isDue(job, now)) {
                continue;
            }
            try {
                triggerJobUseCase.trigger(job.getJobCode(), 0L);
                lastTriggeredAt.put(job.getJobCode(), now);
                triggered++;
            } catch (Exception ex) {
                log.warn("Scheduled job trigger failed for jobCode={}: {}", job.getJobCode(), ex.getMessage());
            }
        }
        return triggered;
    }

    boolean isDue(JobDefinition job, Instant now) {
        String rawCron = job.getCronExpression();
        if (rawCron == null || rawCron.isBlank()) {
            return false;
        }
        try {
            CronExpression cron = CronExpression.parse(rawCron.trim());
            Instant reference = resolveReferenceInstant(job, now);
            ZonedDateTime next = cron.next(ZonedDateTime.ofInstant(reference, ZoneOffset.UTC));
            return next != null && !next.toInstant().isAfter(now);
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid cron expression for jobCode={}: {}", job.getJobCode(), rawCron);
            return false;
        }
    }

    private Instant resolveReferenceInstant(JobDefinition job, Instant now) {
        Instant reference = lastTriggeredAt.get(job.getJobCode());
        if (executionLogRepository != null) {
            List<JobExecutionLog> recent = executionLogRepository.findByJobCode(job.getJobCode(), 1);
            if (recent != null && !recent.isEmpty()) {
                Instant dbLast = recent.get(0).getStartTime();
                if (dbLast != null && (reference == null || dbLast.isAfter(reference))) {
                    reference = dbLast;
                }
            }
        }
        if (reference == null) {
            reference = job.getUpdatedAt() != null ? job.getUpdatedAt() : now.minusSeconds(61);
        }
        return reference;
    }
}
