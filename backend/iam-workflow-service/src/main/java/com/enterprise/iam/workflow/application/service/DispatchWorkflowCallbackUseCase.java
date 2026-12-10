package com.enterprise.iam.workflow.application.service;

import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import com.enterprise.iam.workflow.domain.model.WorkflowCallbackOutbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class DispatchWorkflowCallbackUseCase {

    private static final int MAX_RETRIES = 10;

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
        } catch (Exception ex) {
            int nextRetry = item.retryCount() + 1;
            String nextStatus = nextRetry >= MAX_RETRIES ? "DEAD_LETTER" : "PENDING";
            long backoffSeconds = Math.min(300L, 5L * (1L << Math.min(nextRetry, 6)));
            String errMsg = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (errMsg.length() > 900) {
                errMsg = errMsg.substring(0, 900);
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
}
