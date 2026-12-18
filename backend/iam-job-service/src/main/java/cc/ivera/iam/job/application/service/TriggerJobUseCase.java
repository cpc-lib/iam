package cc.ivera.iam.job.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.job.application.port.out.JobDefinitionRepository;
import cc.ivera.iam.job.application.port.out.JobExecutionLogRepository;
import cc.ivera.iam.job.application.port.out.JobExecutor;
import cc.ivera.iam.job.domain.model.JobDefinition;
import cc.ivera.iam.job.domain.model.JobExecutionLog;
import cc.ivera.iam.job.domain.model.JobExecutionResult;
import cc.ivera.iam.job.domain.model.JobExecutionStatus;
import cc.ivera.iam.job.domain.model.JobStatus;
import cc.ivera.iam.lock.DistributedLockPort;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

public class TriggerJobUseCase {

    private static final long CUSTOM_EPOCH_MS = 1_704_067_200_000L; // 2024-01-01T00:00:00Z
    private static final Duration JOB_EXECUTION_LOCK_LEASE = Duration.ofMinutes(5);

    private final JobDefinitionRepository jobDefinitionRepository;
    private final JobExecutionLogRepository jobExecutionLogRepository;
    private final Map<String, JobExecutor> executors;
    private final Clock clock;
    private final DistributedLockPort distributedLock;
    private final long nodeId;
    private final AuditEventRecorder auditEventRecorder;
    private long lastTimestampMs = -1L;
    private long sequenceBits = 0L;

    public TriggerJobUseCase(
            JobDefinitionRepository jobDefinitionRepository,
            JobExecutionLogRepository jobExecutionLogRepository,
            List<JobExecutor> executorList,
            Clock clock) {
        this(jobDefinitionRepository, jobExecutionLogRepository, executorList, clock, null, 7L);
    }

    public TriggerJobUseCase(
            JobDefinitionRepository jobDefinitionRepository,
            JobExecutionLogRepository jobExecutionLogRepository,
            List<JobExecutor> executorList,
            Clock clock,
            DistributedLockPort distributedLock,
            long nodeId) {
        this(jobDefinitionRepository, jobExecutionLogRepository, executorList, clock, distributedLock, nodeId, null);
    }

    public TriggerJobUseCase(
            JobDefinitionRepository jobDefinitionRepository,
            JobExecutionLogRepository jobExecutionLogRepository,
            List<JobExecutor> executorList,
            Clock clock,
            DistributedLockPort distributedLock,
            long nodeId,
            AuditEventRecorder auditEventRecorder) {
        this.jobDefinitionRepository = jobDefinitionRepository;
        this.jobExecutionLogRepository = jobExecutionLogRepository;
        this.executors = executorList.stream()
                .collect(Collectors.toMap(JobExecutor::jobCode, Function.identity()));
        this.clock = clock;
        this.distributedLock = distributedLock;
        this.nodeId = nodeId & 0x3FFL;
        this.auditEventRecorder = auditEventRecorder;
    }

    public JobExecutionLog trigger(String jobCode, long initiatorTenantId) {
        JobDefinition definition = jobDefinitionRepository.findByJobCode(jobCode)
                .orElseThrow(() -> new NoSuchElementException("Job definition not found for code: " + jobCode));

        if (definition.getStatus() == JobStatus.PAUSED) {
            throw new IllegalStateException("Job is currently PAUSED: " + jobCode);
        }

        JobExecutor executor = executors.get(jobCode);
        if (executor == null) {
            throw new IllegalStateException("No executor registered for job: " + jobCode);
        }

        if (distributedLock != null) {
            String lockKey = "iam:lock:job:exec:" + jobCode;
            Optional<DistributedLockPort.LockHandle> handle = distributedLock.tryLock(lockKey, JOB_EXECUTION_LOCK_LEASE);
            if (handle.isEmpty()) {
                throw new IllegalStateException("IAM_JOB_ALREADY_RUNNING: concurrent execution in progress for " + jobCode);
            }
            try (DistributedLockPort.LockHandle ignored = handle.get()) {
                return executeWithLog(jobCode, executor, initiatorTenantId);
            }
        }
        return executeWithLog(jobCode, executor, initiatorTenantId);
    }

    private JobExecutionLog executeWithLog(String jobCode, JobExecutor executor, long initiatorTenantId) {
        Instant startTime = clock.instant();
        String executionId = UUID.randomUUID().toString();
        long logId = nextLogId();

        JobExecutionLog executionLog = new JobExecutionLog(
                logId,
                jobCode,
                executionId,
                initiatorTenantId,
                JobExecutionStatus.RUNNING,
                startTime,
                null,
                0,
                0,
                null,
                startTime);

        jobExecutionLogRepository.insert(executionLog);

        try {
            JobExecutionResult result = executor.execute();
            Instant endTime = clock.instant();
            if (result.errorMessage() == null) {
                executionLog.complete(result.itemsProcessed(), result.itemsConverged(), endTime);
            } else {
                executionLog.fail(result.errorMessage(), endTime);
            }
        } catch (Exception ex) {
            Instant endTime = clock.instant();
            executionLog.fail(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName(), endTime);
        }

        jobExecutionLogRepository.update(executionLog);
        if (auditEventRecorder != null && initiatorTenantId > 0) {
            String mdcUser = org.slf4j.MDC.get("userId");
            long actorId = (mdcUser != null && mdcUser.matches("^[1-9][0-9]{0,18}$"))
                    ? Long.parseLong(mdcUser)
                    : 1L;
            java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
            detail.put("jobCode", jobCode);
            detail.put("status", executionLog.getStatus().name());
            detail.put("executionId", executionId);
            if (mdcUser == null || !mdcUser.matches("^[1-9][0-9]{0,18}$")) {
                detail.put("actorType", "SYSTEM");
            }
            auditEventRecorder.record(new AuditEvent(
                    initiatorTenantId,
                    actorId,
                    "JOB_TRIGGER",
                    "JOB",
                    logId,
                    detail,
                    null,
                    clock.instant()));
        }
        return executionLog;
    }

    private synchronized long nextLogId() {
        long nowMs = Math.max(clock.millis(), lastTimestampMs);
        if (nowMs == lastTimestampMs) {
            sequenceBits = (sequenceBits + 1L) & 0xFFFL;
            if (sequenceBits == 0L) {
                nowMs = lastTimestampMs + 1L;
            }
        } else {
            sequenceBits = 0L;
        }
        lastTimestampMs = nowMs;
        long elapsed = Math.max(1L, nowMs - CUSTOM_EPOCH_MS);
        return (elapsed << 22) | (nodeId << 12) | sequenceBits;
    }
}
