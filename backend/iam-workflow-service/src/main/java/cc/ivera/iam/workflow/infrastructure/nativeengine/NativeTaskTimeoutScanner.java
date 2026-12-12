package cc.ivera.iam.workflow.infrastructure.nativeengine;

import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.service.HandleApprovalTaskUseCase;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeOverdueTaskRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Periodic SLA timeout scanner for the self-developed Native approval engine (DEF-008).
 * Scans overdue {@code PENDING} tasks in {@code iam_wf_native_task} and executes the configured
 * timeout action ({@code AUTO_APPROVE}, {@code AUTO_REJECT}, or {@code REMIND}).
 */
public final class NativeTaskTimeoutScanner {

    private static final Logger log = LoggerFactory.getLogger(NativeTaskTimeoutScanner.class);

    private static final String LOCK_KEY = "iam:lock:workflow:timeout-scan";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(2);

    private final NativeEnginePersistenceMapper nativeMapper;
    private final HandleApprovalTaskUseCase taskUseCase;
    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final DistributedLockPort distributedLock;

    public NativeTaskTimeoutScanner(
            NativeEnginePersistenceMapper nativeMapper,
            HandleApprovalTaskUseCase taskUseCase,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(nativeMapper, taskUseCase, actionLogRepository, idGenerator, clock, null);
    }

    public NativeTaskTimeoutScanner(
            NativeEnginePersistenceMapper nativeMapper,
            HandleApprovalTaskUseCase taskUseCase,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            DistributedLockPort distributedLock) {
        this.nativeMapper = Objects.requireNonNull(nativeMapper);
        this.taskUseCase = Objects.requireNonNull(taskUseCase);
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.distributedLock = distributedLock;
    }

    @Scheduled(fixedDelayString = "${iam.workflow.timeout-scan-interval-ms:30000}")
    public void scheduledScan() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, () -> scanAndHandleOverdueTasks(50));
            return;
        }
        scanAndHandleOverdueTasks(50);
    }

    public int scanAndHandleOverdueTasks(int batchSize) {
        Instant now = clock.instant();
        List<NativeOverdueTaskRow> overdue = nativeMapper.selectOverduePendingTasks(now, Math.max(1, batchSize));
        int handled = 0;
        for (NativeOverdueTaskRow task : overdue) {
            try {
                String action = task.timeoutAction() == null ? "REMIND" : task.timeoutAction().trim().toUpperCase();
                long assigneeId = Long.parseUnsignedLong(task.assigneeUserId());
                switch (action) {
                    case "AUTO_APPROVE" -> taskUseCase.approveTask(
                            task.tenantId(), task.taskId(), assigneeId, "[SLA 超时自动同意]");
                    case "AUTO_REJECT" -> taskUseCase.rejectTask(
                            task.tenantId(), task.taskId(), assigneeId, "[SLA 超时自动驳回]");
                    default -> {
                        // Atomically claim the due_at slot before recording reminder to prevent duplicate logs (DEF-120).
                        if (nativeMapper.clearTaskDueAt(task.tenantId(), task.taskId()) != 1) {
                            continue;
                        }
                        actionLogRepository.save(new WorkflowActionLog(
                                idGenerator.nextId(),
                                task.tenantId(),
                                task.processInstanceId(),
                                task.businessKey() == null ? task.processInstanceId() : task.businessKey(),
                                task.taskId(),
                                task.activityId(),
                                task.activityName(),
                                "TIMEOUT_REMIND",
                                assigneeId,
                                null,
                                "审批任务已超期，系统触发催办提醒",
                                null,
                                now));
                    }
                }
                handled++;
            } catch (Exception ex) {
                log.warn("Failed to process overdue native task: tenantId={}, taskId={}",
                        task.tenantId(), task.taskId(), ex);
            }
        }
        return handled;
    }
}
