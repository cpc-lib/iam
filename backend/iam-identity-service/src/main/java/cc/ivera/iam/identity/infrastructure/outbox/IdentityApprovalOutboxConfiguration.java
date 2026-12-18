package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.outbox.OutboxEventHandler;
import cc.ivera.iam.outbox.OutboxWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 审批命令 Outbox 生产与消费装配（SPEC §5.4）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityApprovalOutboxConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ApprovalWorkflowOutboxEventCodec approvalWorkflowOutboxEventCodec(ObjectMapper objectMapper) {
        return new ApprovalWorkflowOutboxEventCodec(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean(ApprovalWorkflowOutboxPort.class)
    ApprovalWorkflowOutboxPort approvalWorkflowOutboxPort(
            ObjectProvider<OutboxWriter> outboxWriter,
            ApprovalWorkflowOutboxEventCodec codec,
            PositiveIdGenerator idGenerator) {
        return new JdbcApprovalWorkflowOutboxAppender(
                () -> outboxWriter.getIfAvailable(() -> {
                    throw new IllegalStateException(
                            "IAM_WORKFLOW_ENGINE_UNAVAILABLE: approval workflow append requires the JDBC outbox writer");
                }),
                codec,
                idGenerator);
    }

    @Bean
    OutboxEventHandler approvalWorkflowSubmitOutboxEventHandler(
            ApprovalWorkflowOutboxEventCodec codec,
            ApprovalWorkflowClientPort workflowClientPort,
            PermissionApprovalUseCase permissionApprovalUseCase) {
        return new ApprovalWorkflowOutboxEventHandler(
                JdbcApprovalWorkflowOutboxAppender.SUBMIT_EVENT_TYPE,
                codec,
                workflowClientPort,
                permissionApprovalUseCase);
    }

    @Bean
    OutboxEventHandler approvalWorkflowCancelOutboxEventHandler(
            ApprovalWorkflowOutboxEventCodec codec,
            ApprovalWorkflowClientPort workflowClientPort,
            PermissionApprovalUseCase permissionApprovalUseCase) {
        return new ApprovalWorkflowOutboxEventHandler(
                JdbcApprovalWorkflowOutboxAppender.CANCEL_EVENT_TYPE,
                codec,
                workflowClientPort,
                permissionApprovalUseCase);
    }

    @Bean
    OutboxEventHandler approvalWorkflowResubmitOutboxEventHandler(
            ApprovalWorkflowOutboxEventCodec codec,
            ApprovalWorkflowClientPort workflowClientPort,
            PermissionApprovalUseCase permissionApprovalUseCase) {
        return new ApprovalWorkflowOutboxEventHandler(
                JdbcApprovalWorkflowOutboxAppender.RESUBMIT_EVENT_TYPE,
                codec,
                workflowClientPort,
                permissionApprovalUseCase);
    }
}
