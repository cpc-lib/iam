package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.outbox.OutboxWriter;
import cc.ivera.iam.outbox.model.OutboxEventToAppend;

import java.time.Instant;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 把审批命令写入本地 Outbox 表；委托给强制事务的 JDBC writer，绝不自开事务。
 */
public final class JdbcApprovalWorkflowOutboxAppender implements ApprovalWorkflowOutboxPort {

    public static final String SUBMIT_EVENT_TYPE = "identity.permission-approval.submit";
    public static final String CANCEL_EVENT_TYPE = "identity.permission-approval.cancel";
    public static final String RESUBMIT_EVENT_TYPE = "identity.permission-approval.resubmit";

    private final Supplier<OutboxWriter> writer;
    private final ApprovalWorkflowOutboxEventCodec codec;
    private final PositiveIdGenerator idGenerator;

    public JdbcApprovalWorkflowOutboxAppender(
            Supplier<OutboxWriter> writer,
            ApprovalWorkflowOutboxEventCodec codec,
            PositiveIdGenerator idGenerator) {
        this.writer = Objects.requireNonNull(writer, "writer must not be null");
        this.codec = Objects.requireNonNull(codec, "codec must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
    }

    @Override
    public void appendSubmit(SubmitCommand command, Instant occurredAt) {
        append(SUBMIT_EVENT_TYPE, command.tenantId(), command.requestId(), command.aggregateVersion(),
                codec.encodeSubmit(command), occurredAt);
    }

    @Override
    public void appendCancel(CancelCommand command, Instant occurredAt) {
        append(CANCEL_EVENT_TYPE, command.tenantId(), command.requestId(), command.aggregateVersion(),
                codec.encodeCancel(command), occurredAt);
    }

    @Override
    public void appendResubmit(ResubmitCommand command, Instant occurredAt) {
        append(RESUBMIT_EVENT_TYPE, command.tenantId(), command.requestId(), command.aggregateVersion(),
                codec.encodeResubmit(command), occurredAt);
    }

    private void append(
            String eventType,
            long tenantId,
            long requestId,
            long aggregateVersion,
            String payload,
            Instant occurredAt) {
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        long eventId = idGenerator.nextId();
        writer.get().append(new OutboxEventToAppend(
                eventId,
                eventId,
                tenantId,
                AGGREGATE_TYPE,
                requestId,
                aggregateVersion,
                eventType,
                ApprovalWorkflowOutboxEventCodec.SCHEMA_VERSION,
                payload,
                occurredAt));
    }
}
