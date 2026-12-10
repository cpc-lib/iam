package com.enterprise.iam.workflow.interfaces.http;

import com.enterprise.iam.workflow.application.service.HandleApprovalTaskUseCase;
import com.enterprise.iam.workflow.application.service.StartWorkflowInstanceUseCase;
import com.enterprise.iam.workflow.domain.model.WorkflowInstanceExt;
import com.enterprise.iam.workflow.interfaces.http.dto.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/workflow")
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class InternalWorkflowController {

    private final StartWorkflowInstanceUseCase startUseCase;
    private final HandleApprovalTaskUseCase taskUseCase;

    public InternalWorkflowController(
            StartWorkflowInstanceUseCase startUseCase,
            HandleApprovalTaskUseCase taskUseCase) {
        this.startUseCase = Objects.requireNonNull(startUseCase);
        this.taskUseCase = Objects.requireNonNull(taskUseCase);
    }

    @PostMapping("/instances")
    public ResponseEntity<ApiResponse<StartInstanceResponse>> startInstance(
            @Valid @RequestBody StartInstanceRequest request) {
        String traceId = UUID.randomUUID().toString();
        try {
            WorkflowInstanceExt ext = startUseCase.startInstance(new StartWorkflowInstanceUseCase.StartCommand(
                    Long.parseUnsignedLong(request.tenantId()),
                    Long.parseUnsignedLong(request.requestId()),
                    Long.parseUnsignedLong(request.applicantUserId()),
                    parseNullableUnsigned(request.applicantDepartmentId()),
                    parseNullableUnsigned(request.applicantPositionId()),
                    request.requestType(),
                    Long.parseUnsignedLong(request.targetId()),
                    request.targetName(),
                    request.justification(),
                    request.durationHours() == null ? 168 : request.durationHours()));
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.ok(new StartInstanceResponse(
                            ext.processInstanceId(), ext.workflowKey(), ext.workflowVersion()), traceId));
        } catch (IllegalStateException ex) {
            String msg = ex.getMessage() == null ? "" : ex.getMessage();
            String code = msg.contains("IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED")
                    ? "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED"
                    : msg.contains("IAM_APPROVAL_NO_ELIGIBLE_APPROVER")
                            ? "IAM_APPROVAL_NO_ELIGIBLE_APPROVER"
                            : "IAM_WORKFLOW_START_FAILED";
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(code, msg, traceId));
        }
    }

    @PostMapping("/instances/{requestId}/resubmit")
    public ResponseEntity<ApiResponse<Void>> resubmit(
            @PathVariable String requestId,
            @Valid @RequestBody InternalResubmitRequest request) {
        String traceId = UUID.randomUUID().toString();
        taskUseCase.resubmitByBusinessKey(
                Long.parseUnsignedLong(request.tenantId()),
                requestId,
                Long.parseUnsignedLong(request.applicantUserId()),
                request.justification(),
                request.durationHours() == null ? 168 : request.durationHours());
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/instances/{requestId}/cancel")
    public ResponseEntity<ApiResponse<Void>> cancel(
            @PathVariable String requestId,
            @Valid @RequestBody InternalCancelRequest request) {
        String traceId = UUID.randomUUID().toString();
        taskUseCase.cancelByBusinessKey(
                Long.parseUnsignedLong(request.tenantId()),
                requestId,
                Long.parseUnsignedLong(request.applicantUserId()),
                request.reason());
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    private static Long parseNullableUnsigned(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return Long.parseUnsignedLong(val.trim());
    }

    public record StartInstanceRequest(
            @NotBlank String tenantId,
            @NotBlank String requestId,
            @NotBlank String applicantUserId,
            String applicantDepartmentId,
            String applicantPositionId,
            @NotBlank String requestType,
            @NotBlank String targetId,
            @NotBlank String targetName,
            @NotBlank String justification,
            Integer durationHours) {
    }

    public record StartInstanceResponse(
            String processInstanceId,
            String workflowKey,
            int workflowVersion) {
    }

    public record InternalResubmitRequest(
            @NotBlank String tenantId,
            @NotBlank String applicantUserId,
            @NotBlank String justification,
            Integer durationHours) {
    }

    public record InternalCancelRequest(
            @NotBlank String tenantId,
            @NotBlank String applicantUserId,
            String reason) {
    }
}
