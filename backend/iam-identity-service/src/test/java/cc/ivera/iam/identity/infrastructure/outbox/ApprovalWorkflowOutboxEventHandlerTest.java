package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.outbox.OutboxNonRetryableException;
import cc.ivera.iam.outbox.model.OutboxEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 审批命令 Outbox 消费端契约：解码严格性、元数据校验、幂等回填与可重试/不可重试故障分类（SPEC §5.4）。
 */
class ApprovalWorkflowOutboxEventHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final ApprovalWorkflowOutboxEventCodec codec =
            new ApprovalWorkflowOutboxEventCodec(new ObjectMapper());
    private final ApprovalWorkflowClientPort workflowClient = mock(ApprovalWorkflowClientPort.class);
    private final PermissionApprovalUseCase approvalUseCase = mock(PermissionApprovalUseCase.class);

    @Test
    void submitDispatchesWorkflowAndBackfillsProcessInstance() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE);
        when(workflowClient.startWorkflow(any())).thenReturn(
                new ApprovalWorkflowClientPort.WorkflowStartResult("proc-1001", "role_assign_flow", 2));

        handler.handle(event(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE, submitPayload()));

        ArgumentCaptor<ApprovalWorkflowClientPort.WorkflowStartCommand> captor =
                ArgumentCaptor.forClass(ApprovalWorkflowClientPort.WorkflowStartCommand.class);
        verify(workflowClient).startWorkflow(captor.capture());
        assertThat(captor.getValue().requestId()).isEqualTo(9001L);
        assertThat(captor.getValue().applicantDepartmentId()).isEqualTo(300L);
        assertThat(captor.getValue().requestType()).isEqualTo(ApprovalRequestType.ROLE_ASSIGN);
        verify(approvalUseCase).applyWorkflowStarted(1L, 9001L, "proc-1001", "role_assign_flow", 2);
    }

    @Test
    void cancelDispatchesWorkflowCancel() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.CANCEL_EVENT_TYPE);

        handler.handle(event(JdbcApprovalWorkflowOutboxAppender.CANCEL_EVENT_TYPE,
                codec.encodeCancel(new ApprovalWorkflowOutboxPort.CancelCommand(
                        1L, 9001L, 10L, "no longer needed", 2L))));

        verify(workflowClient).cancelWorkflow(1L, 9001L, 10L, "no longer needed");
        verifyNoInteractions(approvalUseCase);
    }

    @Test
    void resubmitDispatchesWorkflowResubmit() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.RESUBMIT_EVENT_TYPE);

        handler.handle(event(JdbcApprovalWorkflowOutboxAppender.RESUBMIT_EVENT_TYPE,
                codec.encodeResubmit(new ApprovalWorkflowOutboxPort.ResubmitCommand(
                        1L, 9001L, 10L, "revised", 24, 3L))));

        verify(workflowClient).resubmitWorkflow(1L, 9001L, 10L, "revised", 24);
    }

    @Test
    void malformedPayloadIsNotRetried() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE);

        assertThatThrownBy(() -> handler.handle(event(
                JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE, "{\"unexpected\":1}")))
                .isInstanceOf(OutboxNonRetryableException.class);
        verifyNoInteractions(workflowClient);
    }

    @Test
    void aggregateMetadataMismatchIsNotRetried() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE);
        OutboxEvent mismatched = new OutboxEvent(
                7L, 7L, 1L, ApprovalWorkflowOutboxPort.AGGREGATE_TYPE, 1234L, 1L,
                JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE,
                ApprovalWorkflowOutboxEventCodec.SCHEMA_VERSION, submitPayload(), 0, NOW);

        assertThatThrownBy(() -> handler.handle(mismatched))
                .isInstanceOf(OutboxNonRetryableException.class);
        verifyNoInteractions(workflowClient);
    }

    @Test
    void terminalBusinessErrorIsNotRetried() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE);
        when(workflowClient.startWorkflow(any())).thenThrow(new IllegalStateException(
                "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: no active workflow route"));

        assertThatThrownBy(() -> handler.handle(
                event(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE, submitPayload())))
                .isInstanceOf(OutboxNonRetryableException.class)
                .extracting(exception -> ((OutboxNonRetryableException) exception).failureCode())
                .isEqualTo("IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED");
        verify(approvalUseCase, never()).applyWorkflowStarted(anyLong(), anyLong(), any(), any(), any());
    }

    @Test
    void transientFailureStaysRetryable() {
        ApprovalWorkflowOutboxEventHandler handler = handler(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE);
        when(workflowClient.startWorkflow(any())).thenThrow(new IllegalStateException(
                "IAM_WORKFLOW_ENGINE_UNAVAILABLE: unable to reach workflow service"));

        assertThatThrownBy(() -> handler.handle(
                event(JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE, submitPayload())))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(OutboxNonRetryableException.class);
    }

    private ApprovalWorkflowOutboxEventHandler handler(String eventType) {
        return new ApprovalWorkflowOutboxEventHandler(eventType, codec, workflowClient, approvalUseCase);
    }

    private String submitPayload() {
        return codec.encodeSubmit(new ApprovalWorkflowOutboxPort.SubmitCommand(
                1L, 9001L, 10L, 300L, 400L, ApprovalRequestType.ROLE_ASSIGN,
                200L, "OPS", "Need ops", 24, 1L));
    }

    private static OutboxEvent event(String eventType, String payload) {
        return new OutboxEvent(
                7L,
                7L,
                1L,
                ApprovalWorkflowOutboxPort.AGGREGATE_TYPE,
                9001L,
                1L,
                eventType,
                ApprovalWorkflowOutboxEventCodec.SCHEMA_VERSION,
                payload,
                0,
                NOW);
    }
}
