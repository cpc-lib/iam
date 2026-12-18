package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/approvals")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class PermissionApprovalController {

    private final PermissionApprovalUseCase permissionApprovalUseCase;

    public PermissionApprovalController(PermissionApprovalUseCase permissionApprovalUseCase) {
        this.permissionApprovalUseCase = permissionApprovalUseCase;
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(UserAssignmentException.class)
    public ResponseEntity<ApiResponse<Void>> handleUserAssignmentException(UserAssignmentException ex) {
        HttpStatus status = HttpStatus.resolve(ex.httpStatus());
        return ResponseEntity.status(status == null ? HttpStatus.BAD_REQUEST : status)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), UUID.randomUUID().toString()));
    }

    @GetMapping
    @RequirePermission(resource = "approval", operation = "read")
    public ResponseEntity<ApiResponse<List<PermissionApprovalDto>>> listRequests(
            @RequestParam Long tenantId,
            @RequestParam(required = false) String status,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        List<PermissionApprovalDto> dtos = permissionApprovalUseCase.listRequests(resolvedTenantId, status).stream()
                .map(PermissionApprovalDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/{id}")
    @RequirePermission(resource = "approval", operation = "read")
    public ResponseEntity<ApiResponse<PermissionApprovalDto>> getRequest(
            @RequestParam Long tenantId,
            @PathVariable Long id,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        try {
            PermissionApprovalRequest request = permissionApprovalUseCase.getRequest(resolvedTenantId, id);
            return ResponseEntity.ok(ApiResponse.ok(PermissionApprovalDto.from(request), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_APPROVAL_NOT_FOUND", traceId));
        }
    }

    @PostMapping
    @RequirePermission(resource = "approval", operation = "submit")
    public ResponseEntity<ApiResponse<PermissionApprovalDto>> submitRequest(
            @Valid @RequestBody SubmitApprovalRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApplicantId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.applicantUserId());
        try {
            PermissionApprovalRequest saved = request.applicantDepartmentId() == null
                    ? permissionApprovalUseCase.submitRequest(
                            resolvedTenantId,
                            resolvedApplicantId,
                            ApprovalRequestType.valueOf(request.requestType()),
                            request.targetId(),
                            request.targetName(),
                            request.justification(),
                            request.durationHours() == null ? 168 : request.durationHours())
                    : permissionApprovalUseCase.submitRequest(
                            resolvedTenantId,
                            resolvedApplicantId,
                            request.applicantDepartmentId(),
                            ApprovalRequestType.valueOf(request.requestType()),
                            request.targetId(),
                            request.targetName(),
                            request.justification(),
                            request.durationHours() == null ? 168 : request.durationHours());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.ok(PermissionApprovalDto.from(saved), traceId));
        } catch (IllegalStateException ex) {
            return mapApprovalException(ex, "IAM_APPROVAL_SUBMIT_REJECTED", traceId);
        }
    }

    @PostMapping("/{id}/resubmit")
    @RequirePermission(resource = "approval", operation = "submit")
    public ResponseEntity<ApiResponse<PermissionApprovalDto>> resubmitRequest(
            @PathVariable Long id,
            @Valid @RequestBody ResubmitApprovalRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApplicantId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.applicantUserId());
        try {
            PermissionApprovalRequest updated = permissionApprovalUseCase.resubmitRequest(
                    resolvedTenantId,
                    id,
                    resolvedApplicantId,
                    request.justification(),
                    request.durationHours() == null ? 168 : request.durationHours());
            return ResponseEntity.ok(ApiResponse.ok(PermissionApprovalDto.from(updated), traceId));
        } catch (IllegalStateException ex) {
            return mapApprovalException(ex, "IAM_APPROVAL_CONFLICT", traceId);
        }
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(resource = "approval", operation = "cancel")
    public ResponseEntity<ApiResponse<PermissionApprovalDto>> cancelRequest(
            @PathVariable Long id,
            @Valid @RequestBody CancelApprovalRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApplicantId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.applicantUserId());
        try {
            PermissionApprovalRequest cancelled = permissionApprovalUseCase.cancelRequest(
                    resolvedTenantId,
                    id,
                    resolvedApplicantId,
                    request.reason());
            return ResponseEntity.ok(ApiResponse.ok(PermissionApprovalDto.from(cancelled), traceId));
        } catch (IllegalStateException ex) {
            return mapApprovalException(ex, "IAM_APPROVAL_CONFLICT", traceId);
        }
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(resource = "approval", operation = "approve")
    public ResponseEntity<ApiResponse<PermissionApprovalDto>> approveRequest(
            @PathVariable Long id,
            @Valid @RequestBody ApprovalDecisionRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApproverId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.approverUserId());
        try {
            PermissionApprovalRequest approved = permissionApprovalUseCase.approveRequest(
                    resolvedTenantId,
                    id,
                    resolvedApproverId,
                    request.comment());
            return ResponseEntity.ok(ApiResponse.ok(PermissionApprovalDto.from(approved), traceId));
        } catch (IllegalStateException ex) {
            return mapApprovalException(ex, "IAM_APPROVAL_CONFLICT", traceId);
        }
    }

    @PostMapping("/{id}/reject")
    @RequirePermission(resource = "approval", operation = "reject")
    public ResponseEntity<ApiResponse<PermissionApprovalDto>> rejectRequest(
            @PathVariable Long id,
            @Valid @RequestBody ApprovalDecisionRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApproverId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.approverUserId());
        try {
            PermissionApprovalRequest rejected = permissionApprovalUseCase.rejectRequest(
                    resolvedTenantId,
                    id,
                    resolvedApproverId,
                    request.comment());
            return ResponseEntity.ok(ApiResponse.ok(PermissionApprovalDto.from(rejected), traceId));
        } catch (IllegalStateException ex) {
            return mapApprovalException(ex, "IAM_APPROVAL_CONFLICT", traceId);
        }
    }

    private static ResponseEntity<ApiResponse<PermissionApprovalDto>> mapApprovalException(
            IllegalStateException ex,
            String fallbackCode,
            String traceId) {
        String msg = ex.getMessage() == null ? "" : ex.getMessage();
        if (msg.contains("IAM_WORKFLOW_ENGINE_UNAVAILABLE")) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error("IAM_WORKFLOW_ENGINE_UNAVAILABLE", traceId));
        }
        String code = fallbackCode;
        if (msg.contains("IAM_SOD_CONFLICT_VIOLATION")) {
            code = "IAM_SOD_CONFLICT_VIOLATION";
        } else if (msg.contains("IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED")) {
            code = "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED";
        } else if (msg.contains("IAM_APPROVAL_NO_ELIGIBLE_APPROVER")) {
            code = "IAM_APPROVAL_NO_ELIGIBLE_APPROVER";
        } else if (msg.contains("IAM_APPROVAL_SELF_FORBIDDEN")) {
            code = "IAM_APPROVAL_SELF_FORBIDDEN";
        } else if (msg.contains("IAM_APPROVAL_MANAGED_BY_WORKFLOW")) {
            code = "IAM_APPROVAL_MANAGED_BY_WORKFLOW";
        } else if (msg.contains("IAM_APPROVAL_APPLICANT_ONLY")) {
            code = "IAM_APPROVAL_APPLICANT_ONLY";
        } else if (msg.contains("IAM_APPROVAL_INVALID_STATUS")) {
            code = "IAM_APPROVAL_INVALID_STATUS";
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(code, traceId));
    }

    public record SubmitApprovalRequest(
            @NotNull Long tenantId,
            @NotNull Long applicantUserId,
            Long applicantDepartmentId,
            @NotBlank String requestType,
            @NotNull Long targetId,
            @NotBlank String targetName,
            @NotBlank String justification,
            Integer durationHours) {

        public SubmitApprovalRequest(
                Long tenantId,
                Long applicantUserId,
                String requestType,
                Long targetId,
                String targetName,
                String justification,
                Integer durationHours) {
            this(tenantId, applicantUserId, null, requestType, targetId, targetName, justification, durationHours);
        }
    }

    public record ResubmitApprovalRequest(
            @NotNull Long tenantId,
            @NotNull Long applicantUserId,
            @NotBlank String justification,
            Integer durationHours) {
    }

    public record CancelApprovalRequest(
            @NotNull Long tenantId,
            @NotNull Long applicantUserId,
            String reason) {
    }

    public record ApprovalDecisionRequest(
            @NotNull Long tenantId,
            @NotNull Long approverUserId,
            String comment) {
    }

    public record PermissionApprovalDto(
            String id,
            String tenantId,
            String applicantUserId,
            String requestType,
            String targetId,
            String targetName,
            String justification,
            int durationHours,
            String status,
            String processInstanceId,
            String workflowKey,
            Integer workflowVersion,
            String approverUserId,
            String decisionComment,
            Instant decidedAt,
            @NumericLong long version,
            Instant createdAt) {

        public static PermissionApprovalDto from(PermissionApprovalRequest r) {
            return new PermissionApprovalDto(
                    Long.toUnsignedString(r.id()),
                    Long.toUnsignedString(r.tenantId()),
                    Long.toUnsignedString(r.applicantUserId()),
                    r.requestType().name(),
                    Long.toUnsignedString(r.targetId()),
                    r.targetName(),
                    r.justification(),
                    r.durationHours(),
                    r.status().name(),
                    r.processInstanceId(),
                    r.workflowKey(),
                    r.workflowVersion(),
                    r.approverUserId() == null ? null : Long.toUnsignedString(r.approverUserId()),
                    r.decisionComment(),
                    r.decidedAt(),
                    r.version(),
                    r.createdAt());
        }
    }
}
