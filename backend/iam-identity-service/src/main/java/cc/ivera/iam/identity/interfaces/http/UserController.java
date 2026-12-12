package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.identity.application.command.CreateUserCommand;
import cc.ivera.iam.identity.application.command.DisableUserCommand;
import cc.ivera.iam.identity.application.command.EnableUserCommand;
import cc.ivera.iam.identity.application.command.UpdateUserCommand;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.DisableUserUseCase;
import cc.ivera.iam.identity.application.service.EnableUserUseCase;
import cc.ivera.iam.identity.application.service.GetUserDetailUseCase;
import cc.ivera.iam.identity.application.service.KickUserSessionsUseCase;
import cc.ivera.iam.identity.application.service.ListUsersUseCase;
import cc.ivera.iam.identity.application.service.ResetUserPasswordUseCase;
import cc.ivera.iam.identity.application.service.UpdateUserUseCase;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.interfaces.http.dto.CreateUserRequest;
import cc.ivera.iam.identity.interfaces.http.dto.PageResponse;
import cc.ivera.iam.identity.interfaces.http.dto.UpdateUserRequest;
import cc.ivera.iam.identity.interfaces.http.dto.UserDetailDto;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.identity.interfaces.http.dto.UserResponse;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/users")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class UserController {

    private final CreateUserUseCase createUserUseCase;
    private final UpdateUserUseCase updateUserUseCase;
    private final DisableUserUseCase disableUserUseCase;
    private final EnableUserUseCase enableUserUseCase;
    private final ListUsersUseCase listUsersUseCase;
    private final GetUserDetailUseCase getUserDetailUseCase;
    private final KickUserSessionsUseCase kickUserSessionsUseCase;
    private final ResetUserPasswordUseCase resetUserPasswordUseCase;
    private final UserRepository userRepository;

    public UserController(CreateUserUseCase createUserUseCase, DisableUserUseCase disableUserUseCase) {
        this(createUserUseCase, null, disableUserUseCase, null, null, null, null, null, null);
    }

    @Autowired
    public UserController(
            CreateUserUseCase createUserUseCase,
            UpdateUserUseCase updateUserUseCase,
            DisableUserUseCase disableUserUseCase,
            EnableUserUseCase enableUserUseCase,
            ListUsersUseCase listUsersUseCase,
            GetUserDetailUseCase getUserDetailUseCase,
            KickUserSessionsUseCase kickUserSessionsUseCase,
            ResetUserPasswordUseCase resetUserPasswordUseCase,
            UserRepository userRepository) {
        this.createUserUseCase = Objects.requireNonNull(createUserUseCase);
        this.updateUserUseCase = updateUserUseCase;
        this.disableUserUseCase = Objects.requireNonNull(disableUserUseCase);
        this.enableUserUseCase = enableUserUseCase;
        this.listUsersUseCase = listUsersUseCase;
        this.getUserDetailUseCase = getUserDetailUseCase;
        this.kickUserSessionsUseCase = kickUserSessionsUseCase;
        this.resetUserPasswordUseCase = resetUserPasswordUseCase;
        this.userRepository = userRepository;
    }

    private boolean isPlatformAdmin(Long tenantId, Long userId) {
        return tenantId != null && tenantId > 0
                && userId != null && userId > 0
                && userRepository != null
                && userRepository.isPlatformAdmin(tenantId, userId);
    }

    private void checkSuperAdminCannotModifyTenantUser(
            Long headerTenantId, Long callerUserId, Long queryTenantId, long userId, String action) {
        if (!isPlatformAdmin(headerTenantId, callerUserId)) {
            return;
        }
        Long userTenantId = (queryTenantId != null && queryTenantId > 0) ? queryTenantId : null;
        if (userTenantId == null && userRepository != null) {
            userTenantId = userRepository.findTenantIdByUserId(userId);
        }
        if (userTenantId != null && !userTenantId.equals(headerTenantId)) {
            boolean isTenantAdmin = userRepository != null
                    && userRepository.isTenantAdministrator(userTenantId, userId);
            if (!isTenantAdmin) {
                throw new SecurityException("超级系统管理员只能管理租户管理员，不能" + action + "租户下的其他普通用户 (用户所属租户: " + userTenantId + ")");
            }
        }
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException e) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(e.errorCode(), e.getMessage(), traceId));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ApiResponse<Void>> handleSecurityException(SecurityException e) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("IAM_PERMISSION_DENIED", e.getMessage(), traceId));
    }

    private long resolveCallerTenantId(HttpServletRequest httpRequest, Long headerTenantId, Long queryTenantId) {
        if (TrustedRequestContextResolver.current(httpRequest).isPresent()) {
            return TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        }
        Long candidate = (headerTenantId != null && headerTenantId > 0) ? headerTenantId : queryTenantId;
        return TrustedRequestContextResolver.resolveTenantId(httpRequest, candidate);
    }

    private Long resolveCallerUserId(HttpServletRequest httpRequest, Long headerUserId) {
        if (TrustedRequestContextResolver.current(httpRequest).isPresent()) {
            return TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        }
        return headerUserId;
    }

    private Long resolveTenantIdForList(
            HttpServletRequest httpRequest, Long headerTenantId, Long headerUserId, Long queryTenantId) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        if (isPlatformAdmin(callerTenantId, callerUserId)) {
            return (queryTenantId != null && queryTenantId > 0) ? queryTenantId : null;
        }
        if (TrustedRequestContextResolver.current(httpRequest).isPresent() && queryTenantId != null) {
            TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        }
        return callerTenantId;
    }

    private long resolveTenantIdForWrite(
            HttpServletRequest httpRequest, Long headerTenantId, Long headerUserId, Long queryTenantId) {
        return resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId, 0L);
    }

    private long resolveTenantIdForWrite(
            HttpServletRequest httpRequest, Long headerTenantId, Long headerUserId, Long queryTenantId, long userId) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        if (isPlatformAdmin(callerTenantId, callerUserId)) {
            if (queryTenantId != null && queryTenantId > 0) {
                return queryTenantId;
            }
            if (userId > 0 && userRepository != null) {
                Long found = userRepository.findTenantIdByUserId(userId);
                if (found != null && found > 0) {
                    return found;
                }
            }
            return callerTenantId;
        }
        if (TrustedRequestContextResolver.current(httpRequest).isPresent() && queryTenantId != null) {
            TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        }
        return callerTenantId;
    }

    @GetMapping("/count")
    @RequirePermission(resource = "user", operation = "read")
    public ResponseEntity<ApiResponse<Long>> count(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestParam(value = "status", required = false) String status,
            HttpServletRequest httpRequest) {
        Long tenantId = resolveTenantIdForList(httpRequest, headerTenantId, headerUserId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (listUsersUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(0L, traceId));
        }
        UserStatus userStatus = status != null && !status.isBlank() ? UserStatus.valueOf(status.trim().toUpperCase()) : null;
        long total = listUsersUseCase.countUsers(tenantId, userStatus);
        return ResponseEntity.ok(ApiResponse.ok(total, traceId));
    }

    @PostMapping
    @RequirePermission(resource = "user", operation = "create")
    public ResponseEntity<ApiResponse<UserResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @Valid @RequestBody CreateUserRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new CreateUserCommand(
                tenantId,
                request.displayName(),
                request.identity().type(),
                request.identity().value(),
                request.initialPassword(),
                request.departmentId(),
                request.positionId(),
                request.email(),
                request.phone(),
                traceId);
        var result = createUserUseCase.create(command);
        var response = new UserResponse(result.userId(), result.status(), result.version());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(response, traceId));
    }

    @GetMapping
    @RequirePermission(resource = "user", operation = "read")
    public ResponseEntity<ApiResponse<PageResponse<UserDetailDto>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "departmentId", required = false) Long departmentId,
            @RequestParam(value = "positionId", required = false) Long positionId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "pageSize", required = false) Integer pageSize,
            HttpServletRequest httpRequest) {
        Long tenantId = resolveTenantIdForList(httpRequest, headerTenantId, headerUserId, queryTenantId);
        int finalPageSize = (pageSize != null && pageSize > 0) ? pageSize : ((size != null && size > 0) ? size : 20);
        String traceId = UUID.randomUUID().toString();
        if (listUsersUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(new PageResponse<>(List.of(), 0L, page, finalPageSize), traceId));
        }
        UserStatus userStatus = status != null && !status.isBlank() ? UserStatus.valueOf(status.trim().toUpperCase()) : null;
        var result = listUsersUseCase.listUsers(tenantId, keyword, departmentId, positionId, userStatus, page, finalPageSize);
        List<UserDetailDto> dtos = result.items().stream().map(this::toDetailDto).toList();
        return ResponseEntity.ok(ApiResponse.ok(new PageResponse<>(dtos, result.total(), result.page(), result.pageSize()), traceId));
    }

    @GetMapping("/{userId}")
    @RequirePermission(resource = "user", operation = "read")
    public ResponseEntity<ApiResponse<UserDetailDto>> getDetail(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            HttpServletRequest httpRequest) {
        long tenantId = resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (getUserDetailUseCase == null) {
            return ResponseEntity.notFound().build();
        }
        return getUserDetailUseCase.getDetail(tenantId, userId)
                .map(u -> ResponseEntity.ok(ApiResponse.ok(toDetailDto(u), traceId)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{userId}")
    @RequirePermission(resource = "user", operation = "update")
    public ResponseEntity<ApiResponse<UserResponse>> update(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            @Valid @RequestBody UpdateUserRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        checkSuperAdminCannotModifyTenantUser(callerTenantId, callerUserId, queryTenantId, userId, "修改");
        long tenantId = resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (updateUserUseCase == null) {
            throw new UnsupportedOperationException("update user not supported");
        }
        var command = new UpdateUserCommand(
                tenantId,
                userId,
                request.displayName(),
                request.email(),
                request.phone(),
                request.departmentId(),
                request.positionId(),
                request.version(),
                traceId);
        User updated = updateUserUseCase.update(command);
        var response = new UserResponse(updated.id(), updated.status(), updated.version());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PostMapping("/{userId}/enable")
    @RequirePermission(resource = "user", operation = "enable")
    public ResponseEntity<ApiResponse<UserResponse>> enable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            @Valid @RequestBody(required = false) EnableRequest request,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        checkSuperAdminCannotModifyTenantUser(callerTenantId, callerUserId, queryTenantId, userId, "启用");
        long tenantId = resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId, userId);
        String traceId = UUID.randomUUID().toString();
        if (enableUserUseCase == null) {
            throw new UnsupportedOperationException("enable user not supported");
        }
        Long version = (request != null && request.version() != null) ? request.version() : 0L;
        String reason = (request != null) ? request.reason() : null;
        var command = new EnableUserCommand(tenantId, userId, version, reason, traceId);
        User enabled = enableUserUseCase.enable(command);
        var response = new UserResponse(enabled.id(), enabled.status(), enabled.version());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PostMapping("/{userId}/disable")
    @RequirePermission(resource = "user", operation = "disable")
    public ResponseEntity<ApiResponse<UserResponse>> disable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            @Valid @RequestBody(required = false) DisableRequest request,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        if (callerUserId != null && callerUserId.equals(userId)) {
            throw new SecurityException("管理员不能停用自己的账号");
        }
        checkSuperAdminCannotModifyTenantUser(callerTenantId, callerUserId, queryTenantId, userId, "停用");
        long tenantId = resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId, userId);
        String traceId = UUID.randomUUID().toString();
        Long version = (request != null && request.version() != null) ? request.version() : 0L;
        String reason = (request != null && request.reason() != null) ? request.reason() : "管理员停用账号";
        var command = new DisableUserCommand(tenantId, userId, version, reason, traceId);
        var result = disableUserUseCase.disable(command);
        var response = new UserResponse(result.userId(), result.status(), result.version());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PostMapping("/{userId}/sessions/kick")
    @RequirePermission(resource = "user", operation = "kick-sessions")
    public ResponseEntity<ApiResponse<Void>> kickSessions(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        if (callerUserId != null && callerUserId.equals(userId)) {
            throw new SecurityException("管理员不能强退当前登录账号");
        }
        checkSuperAdminCannotModifyTenantUser(callerTenantId, callerUserId, queryTenantId, userId, "强退");
        long tenantId = resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId, userId);
        String traceId = UUID.randomUUID().toString();
        if (kickUserSessionsUseCase != null) {
            kickUserSessionsUseCase.kick(tenantId, userId);
        }
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/{userId}/reset-password")
    @RequirePermission(resource = "user", operation = "reset-password")
    public ResponseEntity<ApiResponse<ResetPasswordResponse>> resetPassword(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            @Valid @RequestBody(required = false) ResetPasswordRequest request,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        checkSuperAdminCannotModifyTenantUser(callerTenantId, callerUserId, queryTenantId, userId, "重置密码");
        Long targetTenantId = isPlatformAdmin(callerTenantId, callerUserId)
                ? ((queryTenantId != null && queryTenantId > 0) ? queryTenantId : callerTenantId)
                : resolveTenantIdForWrite(httpRequest, headerTenantId, headerUserId, queryTenantId, userId);
        String traceId = UUID.randomUUID().toString();
        if (resetUserPasswordUseCase == null) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error("RESET_PASSWORD_NOT_AVAILABLE", "重置密码服务未初始化", traceId));
        }
        try {
            String proposedPassword = (request != null) ? request.newPassword() : null;
            String reason = (request != null) ? request.reason() : null;
            ResetUserPasswordUseCase.ResetPasswordResult result =
                    resetUserPasswordUseCase.resetPassword(
                            callerTenantId, callerUserId, targetTenantId, userId, proposedPassword, reason);
            var response = new ResetPasswordResponse(
                    String.valueOf(result.userId()),
                    String.valueOf(result.tenantId()),
                    result.newPassword(),
                    result.isTemporary());
            return ResponseEntity.ok(ApiResponse.ok(response, traceId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("IAM_PERMISSION_DENIED", e.getMessage(), traceId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("IAM_VALIDATION_FAILED", e.getMessage(), traceId));
        }
    }

    private UserDetailDto toDetailDto(User user) {
        if (user == null) {
            return null;
        }
        boolean isTenantAdmin = (userRepository != null)
                && userRepository.isTenantAdministrator(user.tenantId(), user.id());
        return new UserDetailDto(
                user.id(),
                user.id(),
                user.tenantId(),
                user.username(),
                user.displayName(),
                user.displayName(),
                user.email(),
                user.phone(),
                user.departmentId(),
                user.positionId(),
                user.status().name(),
                user.version(),
                user.createdAt(),
                user.updatedAt(),
                isTenantAdmin);
    }

    public record DisableRequest(Long version, String reason) {
    }

    public record EnableRequest(Long version, String reason) {
    }

    public record ResetPasswordRequest(String newPassword, String reason) {
    }

    public record ResetPasswordResponse(String userId, String tenantId, String newPassword, boolean isTemporary) {
    }
}
