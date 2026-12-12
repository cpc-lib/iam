package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class DispatchWorkflowCallbackUseCase {

    private static final Logger log = LoggerFactory.getLogger(DispatchWorkflowCallbackUseCase.class);
    private static final int MAX_RETRIES = 5;

    private final WorkflowCallbackOutboxRepository outboxRepository;
    private final IdentityDirectoryClientPort identityDirectoryClientPort;
    private final Clock clock;

    public DispatchWorkflowCallbackUseCase(
            WorkflowCallbackOutboxRepository outboxRepository,
            IdentityDirectoryClientPort identityDirectoryClientPort,
            Clock clock) {
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.identityDirectoryClientPort = Objects.requireNonNull(identityDirectoryClientPort);
        this.clock = Objects.requireNonNull(clock);
    }

    public int dispatchPendingBatch(int limit) {
        Instant now = clock.instant();
        List<WorkflowCallbackOutbox> batch = outboxRepository.findDuePending(now, limit);
        int sent = 0;
        for (WorkflowCallbackOutbox item : batch) {
            if (dispatchSingle(item)) {
                sent++;
            }
        }
        return sent;
    }

    public boolean dispatchSingle(WorkflowCallbackOutbox item) {
        Instant now = clock.instant();
        try {
            long requestId = Long.parseUnsignedLong(item.businessKey());
            identityDirectoryClientPort.deliverWorkflowCallback(
                    item.tenantId(),
                    requestId,
                    item.idempotencyKey(),
                    item.finalStatus(),
                    item.finalApproverUserId(),
                    item.finalComment());
            outboxRepository.markSent(item.id(), now);
            return true;
        } catch (IllegalArgumentException ex) {
            // Deterministic payload/key corruption (including NumberFormatException): dead-letter immediately
            String errMsg = truncateError(ex);
            log.error("Workflow callback outbox id={} businessKey={} dead-lettered immediately due to invalid data: {}",
                    item.id(), item.businessKey(), errMsg);
            outboxRepository.markRetryFailed(
                    item.id(),
                    MAX_RETRIES,
                    now,
                    "DEAD_LETTER",
                    errMsg,
                    now);
            return false;
        } catch (Exception ex) {
            int nextRetry = item.retryCount() + 1;
            String nextStatus = nextRetry >= MAX_RETRIES ? "DEAD_LETTER" : "PENDING";
            long backoffSeconds = Math.min(300L, 5L * (1L << Math.min(nextRetry, 6)));
            String errMsg = truncateError(ex);
            if ("DEAD_LETTER".equals(nextStatus)) {
                log.error("Workflow callback outbox id={} businessKey={} reached MAX_RETRIES={} -> DEAD_LETTER: {}",
                        item.id(), item.businessKey(), MAX_RETRIES, errMsg);
            } else {
                log.warn("Workflow callback outbox id={} businessKey={} retry {}/{} failed: {}",
                        item.id(), item.businessKey(), nextRetry, MAX_RETRIES, errMsg);
            }
            outboxRepository.markRetryFailed(
                    item.id(),
                    nextRetry,
                    now.plus(Duration.ofSeconds(backoffSeconds)),
                    nextStatus,
                    errMsg,
                    now);
            return false;
        }
    }

    private static String truncateError(Exception ex) {
        String errMsg = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        return errMsg.length() > 900 ? errMsg.substring(0, 900) : errMsg;
    }
}
