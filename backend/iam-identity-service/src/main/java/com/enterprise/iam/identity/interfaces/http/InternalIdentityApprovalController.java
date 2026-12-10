package com.enterprise.iam.identity.interfaces.http;

import com.enterprise.iam.identity.application.service.PermissionApprovalUseCase;
import com.enterprise.iam.identity.application.service.QueryAssigneeDirectoryUseCase;
import com.enterprise.iam.identity.domain.model.ApprovalStatus;
import com.enterprise.iam.identity.domain.model.PermissionApprovalRequest;
import com.enterprise.iam.identity.domain.model.User;
import com.enterprise.iam.identity.interfaces.http.dto.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class InternalIdentityApprovalController {

    private final QueryAssigneeDirectoryUseCase queryAssigneeDirectoryUseCase;
    private final PermissionApprovalUseCase permissionApprovalUseCase;

    public InternalIdentityApprovalController(
            QueryAssigneeDirectoryUseCase queryAssigneeDirectoryUseCase,
            PermissionApprovalUseCase permissionApprovalUseCase) {
        this.queryAssigneeDirectoryUseCase = Objects.requireNonNull(queryAssigneeDirectoryUseCase);
        this.permissionApprovalUseCase = Objects.requireNonNull(permissionApprovalUseCase);
    }

    @GetMapping("/identity/assignee-directory")
    public ResponseEntity<ApiResponse<List<DirectoryUserDto>>> resolveAssigneeDirectory(
            @RequestParam long tenantId,
            @RequestParam(required = false) List<Long> userIds,
            @RequestParam(required = false) List<Long> roleIds,
            @RequestParam(required = false) List<Long> positionIds) {
        String traceId = UUID.randomUUID().toString();
        List<DirectoryUserDto> dtos = queryAssigneeDirectoryUseCase
                .resolveActiveUsers(tenantId, userIds, roleIds, positionIds)
                .stream()
                .map(DirectoryUserDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/identity/users/{userId}")
    public ResponseEntity<ApiResponse<DirectoryUserDto>> getUser(
            @RequestParam long tenantId,
            @PathVariable long userId) {
        String traceId = UUID.randomUUID().toString();
        return queryAssigneeDirectoryUseCase.findUser(tenantId, userId)
                .map(u -> ResponseEntity.ok(ApiResponse.ok(DirectoryUserDto.from(u), traceId)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("IAM_USER_NOT_FOUND", traceId)));
    }

    @GetMapping("/identity/departments/{departmentId}/members")
    public ResponseEntity<ApiResponse<List<DepartmentMemberDirectoryDto>>> listDepartmentMembers(
            @RequestParam long tenantId,
            @PathVariable long departmentId) {
        String traceId = UUID.randomUUID().toString();
        List<DepartmentMemberDirectoryDto> dtos = queryAssigneeDirectoryUseCase
                .listDepartmentMembers(tenantId, departmentId)
                .stream()
                .map(DepartmentMemberDirectoryDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/identity/departments/{departmentId}/members/count")
    public ResponseEntity<ApiResponse<Integer>> countDepartmentMembers(
            @RequestParam long tenantId,
            @PathVariable long departmentId) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.ok(ApiResponse.ok(
                queryAssigneeDirectoryUseCase.countDepartmentMembers(tenantId, departmentId), traceId));
    }

    @PostMapping("/approvals/{requestId}/workflow-callback")
    public ResponseEntity<ApiResponse<PermissionApprovalController.PermissionApprovalDto>> handleWorkflowCallback(
            @PathVariable long requestId,
            @Valid @RequestBody WorkflowCallbackRequest request) {
        String traceId = UUID.randomUUID().toString();
        try {
            PermissionApprovalRequest updated = permissionApprovalUseCase.handleWorkflowCallback(
                    request.tenantId(),
                    requestId,
                    ApprovalStatus.valueOf(request.status()),
                    request.approverUserId(),
                    request.comment());
            return ResponseEntity.ok(ApiResponse.ok(
                    PermissionApprovalController.PermissionApprovalDto.from(updated), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_APPROVAL_NOT_FOUND", traceId));
        }
    }

    public record WorkflowCallbackRequest(
            @NotNull Long tenantId,
            @NotBlank String status,
            Long approverUserId,
            String comment) {
    }

    public record DepartmentMemberDirectoryDto(
            String userId,
            String username,
            String displayName,
            String email,
            String phone,
            String status,
            String departmentId,
            String positionId) {

        public static DepartmentMemberDirectoryDto from(User user) {
            return new DepartmentMemberDirectoryDto(
                    Long.toUnsignedString(user.id()),
                    user.username(),
                    user.displayName(),
                    user.email(),
                    user.phone(),
                    user.status().name(),
                    user.departmentId() == null ? null : Long.toUnsignedString(user.departmentId()),
                    user.positionId() == null ? null : Long.toUnsignedString(user.positionId()));
        }
    }

    public record DirectoryUserDto(
            String userId,
            String username,
            String displayName,
            String departmentId,
            String positionId,
            String status) {

        public static DirectoryUserDto from(User user) {
            return new DirectoryUserDto(
                    Long.toUnsignedString(user.id()),
                    user.username(),
                    user.displayName(),
                    user.departmentId() == null ? null : Long.toUnsignedString(user.departmentId()),
                    user.positionId() == null ? null : Long.toUnsignedString(user.positionId()),
                    user.status().name());
        }
    }
}
