package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.outbox.OutboxEventHandler;
import cc.ivera.iam.outbox.OutboxNonRetryableException;
import cc.ivera.iam.outbox.model.OutboxEvent;

import java.util.Objects;
import java.util.Set;

/**
 * 审批命令 Outbox 事件的唯一消费者：把事件转成一次 iam-workflow-service 内部 HTTP 调用。
 *
 * <p>幂等与故障分类（SPEC §5.4）：</p>
 * <ul>
 *   <li>submit 成功后回填 {@code processInstanceId} 并把状态推进到 {@code IN_PROGRESS}；
 *       重复投递命中 0 行视为幂等成功（对端 start 亦按 businessKey 幂等）。</li>
 *   <li>业务终态错误（如路由未配置、无可用审批人、申请人越权、状态冲突）标记为不可重试，
 *       直接进死信等待人工处置；网络抖动、下游 5xx 一律交给 relay 指数退避重试。</li>
 * </ul>
 */
public final class ApprovalWorkflowOutboxEventHandler implements OutboxEventHandler {

    private static final Set<String> TERMINAL_ERROR_CODES = Set.of(
            "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED",
            "IAM_APPROVAL_NO_ELIGIBLE_APPROVER",
            "IAM_APPROVAL_APPLICANT_ONLY",
            "IAM_APPROVAL_INVALID_STATUS",
            "IAM_APPROVAL_ALREADY_DECIDED");

    private final String eventType;
    private final ApprovalWorkflowOutboxEventCodec codec;
    private final ApprovalWorkflowClientPort workflowClient;
    private final PermissionApprovalUseCase approvalUseCase;

    public ApprovalWorkflowOutboxEventHandler(
            String eventType,
            ApprovalWorkflowOutboxEventCodec codec,
            ApprovalWorkflowClientPort workflowClient,
            PermissionApprovalUseCase approvalUseCase) {
        this.eventType = Objects.requireNonNull(eventType, "eventType must not be null");
        this.codec = Objects.requireNonNull(codec, "codec must not be null");
        this.workflowClient = Objects.requireNonNull(workflowClient, "workflowClient must not be null");
        this.approvalUseCase = Objects.requireNonNull(approvalUseCase, "approvalUseCase must not be null");
    }

    @Override
    public String eventType() {
        return eventType;
    }

    @Override
    public int schemaVersion() {
        return ApprovalWorkflowOutboxEventCodec.SCHEMA_VERSION;
    }

    @Override
    public void handle(OutboxEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        if (!ApprovalWorkflowOutboxPort.AGGREGATE_TYPE.equals(event.aggregateType())) {
            throw new OutboxNonRetryableException("INVALID_EVENT_METADATA");
        }
        if (JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE.equals(eventType)) {
            ApprovalWorkflowOutboxPort.SubmitCommand command =
                    decode(() -> codec.decodeSubmit(event.payload()));
            requireMetadata(event, command.tenantId(), command.requestId());
            ApprovalWorkflowClientPort.WorkflowStartResult started = dispatch(() ->
                    workflowClient.startWorkflow(new ApprovalWorkflowClientPort.WorkflowStartCommand(
                            command.tenantId(),
                            command.requestId(),
                            command.applicantUserId(),
                            command.applicantDepartmentId(),
                            command.applicantPositionId(),
                            command.requestType(),
                            command.targetId(),
                            command.targetName(),
                            command.justification(),
                            command.durationHours())));
            approvalUseCase.applyWorkflowStarted(
                    command.tenantId(),
                    command.requestId(),
                    started.processInstanceId(),
                    started.workflowKey(),
                    started.workflowVersion());
            return;
        }
        if (JdbcApprovalWorkflowOutboxAppender.CANCEL_EVENT_TYPE.equals(eventType)) {
            ApprovalWorkflowOutboxPort.CancelCommand command =
                    decode(() -> codec.decodeCancel(event.payload()));
            requireMetadata(event, command.tenantId(), command.requestId());
            dispatch(() -> {
                workflowClient.cancelWorkflow(
                        command.tenantId(), command.requestId(), command.applicantUserId(), command.reason());
                return null;
            });
            return;
        }
        if (JdbcApprovalWorkflowOutboxAppender.RESUBMIT_EVENT_TYPE.equals(eventType)) {
            ApprovalWorkflowOutboxPort.ResubmitCommand command =
                    decode(() -> codec.decodeResubmit(event.payload()));
            requireMetadata(event, command.tenantId(), command.requestId());
            dispatch(() -> {
                workflowClient.resubmitWorkflow(
                        command.tenantId(),
                        command.requestId(),
                        command.applicantUserId(),
                        command.justification(),
                        command.durationHours());
                return null;
            });
            return;
        }
        throw new OutboxNonRetryableException("UNSUPPORTED_EVENT_TYPE");
    }

    private static <T> T decode(java.util.function.Supplier<T> decoder) {
        try {
            return decoder.get();
        } catch (ApprovalWorkflowOutboxEventCodec.EventFormatException | IllegalArgumentException exception) {
            throw new OutboxNonRetryableException("INVALID_EVENT_PAYLOAD", exception);
        }
    }

    private static void requireMetadata(OutboxEvent event, long tenantId, long requestId) {
        if (event.tenantId() != tenantId || event.aggregateId() != requestId) {
            throw new OutboxNonRetryableException("INVALID_EVENT_METADATA");
        }
    }

    private static <T> T dispatch(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (IllegalStateException exception) {
            String code = errorCode(exception);
            if (code != null && TERMINAL_ERROR_CODES.contains(code)) {
                throw new OutboxNonRetryableException(code, exception);
            }
            throw exception;
        }
    }

    private static String errorCode(IllegalStateException exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return null;
        }
        int separator = message.indexOf(':');
        String code = (separator < 0 ? message : message.substring(0, separator)).trim();
        return code.isEmpty() || code.contains(" ") ? null : code;
    }
}
