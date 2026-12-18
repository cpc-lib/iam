package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.application.service.LeaveRequestUseCase;
import cc.ivera.iam.identity.domain.model.LeaveRequest;
import cc.ivera.iam.identity.domain.model.LeaveRequestStatus;
import cc.ivera.iam.identity.domain.model.LeaveType;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/leave-requests")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class LeaveRequestController {

    private final LeaveRequestUseCase leaveRequestUseCase;

    public LeaveRequestController(LeaveRequestUseCase leaveRequestUseCase) {
        this.leaveRequestUseCase = Objects.requireNonNull(leaveRequestUseCase, "leaveRequestUseCase must not be null");
    }

    @PostMapping
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> submit(
            HttpServletRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @Valid @RequestBody SubmitLeaveRequestPayload payload) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorUserId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        LeaveRequest created = leaveRequestUseCase.submit(
                tenantId,
                actorUserId,
                payload.applicantDepartmentId(),
                payload.leaveType(),
                payload.startDate(),
                payload.endDate(),
                payload.reason());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(toResponse(created), requestId));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<LeaveRequestPageResponse>> list(
            HttpServletRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @RequestParam(value = "mineOnly", defaultValue = "false") boolean mineOnly,
            @RequestParam(value = "status", required = false) LeaveRequestStatus status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        Long applicantUserId = mineOnly
                ? TrustedRequestContextResolver.resolveSubjectId(request, headerUserId)
                : null;
        LeaveRequestUseCase.LeaveRequestPage result = leaveRequestUseCase.list(
                tenantId, applicantUserId, status, page, pageSize);
        List<LeaveRequestResponse> items = result.items().stream().map(LeaveRequestController::toResponse).toList();
        return ResponseEntity.ok(ApiResponse.ok(
                new LeaveRequestPageResponse(items, result.total(), result.page(), result.pageSize()),
                requestId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> detail(
            HttpServletRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @PathVariable("id") long id) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        LeaveRequest item = leaveRequestUseCase.getDetail(tenantId, id);
        return ResponseEntity.ok(ApiResponse.ok(toResponse(item), requestId));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> cancel(
            HttpServletRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @PathVariable("id") long id) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorUserId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        LeaveRequest updated = leaveRequestUseCase.cancel(tenantId, id, actorUserId);
        return ResponseEntity.ok(ApiResponse.ok(toResponse(updated), requestId));
    }

    /**
     * Decoupled approval-result callback endpoint invoked by the workflow/approval engine
     * to transition the leave business record to APPROVED or REJECTED.
     */
    @PostMapping("/{id}/approval-callback")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> approvalCallback(
            HttpServletRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @PathVariable("id") long id,
            @Valid @RequestBody ApprovalCallbackPayload payload) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorUserId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        LeaveRequest updated = leaveRequestUseCase.applyApprovalResult(tenantId, id, actorUserId, payload.status());
        return ResponseEntity.ok(ApiResponse.ok(toResponse(updated), requestId));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("LEAVE_BAD_REQUEST", ex.getMessage(), null));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error("LEAVE_STATE_CONFLICT", ex.getMessage(), null));
    }

    private static LeaveRequestResponse toResponse(LeaveRequest item) {
        return new LeaveRequestResponse(
                String.valueOf(item.id()),
                String.valueOf(item.tenantId()),
                String.valueOf(item.applicantUserId()),
                item.applicantDepartmentId() == null ? null : String.valueOf(item.applicantDepartmentId()),
                item.leaveType().name(),
                item.startDate(),
                item.endDate(),
                item.workingDays(),
                item.reason(),
                item.status().name(),
                item.version(),
                item.createdAt(),
                item.updatedAt());
    }

    public record SubmitLeaveRequestPayload(
            Long applicantDepartmentId,
            @NotNull LeaveType leaveType,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotBlank @Size(max = 512) String reason) {
    }

    public record ApprovalCallbackPayload(
            @NotNull LeaveRequestStatus status) {
    }

    public record LeaveRequestResponse(
            String id,
            String tenantId,
            String applicantUserId,
            String applicantDepartmentId,
            String leaveType,
            LocalDate startDate,
            LocalDate endDate,
            int workingDays,
            String reason,
            String status,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record LeaveRequestPageResponse(
            List<LeaveRequestResponse> items,
            long total,
            int page,
            int pageSize) {
    }
}
