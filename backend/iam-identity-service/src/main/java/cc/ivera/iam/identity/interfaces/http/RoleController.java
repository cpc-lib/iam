package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.identity.application.command.BindUserRoleCommand;
import cc.ivera.iam.identity.application.command.CreateRoleCommand;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.BindUserRoleUseCase;
import cc.ivera.iam.identity.application.service.CreateRoleUseCase;
import cc.ivera.iam.identity.application.service.DeleteRoleUseCase;
import cc.ivera.iam.identity.application.service.DisableRoleUseCase;
import cc.ivera.iam.identity.application.service.EnableRoleUseCase;
import cc.ivera.iam.identity.application.service.GetRoleMenusUseCase;
import cc.ivera.iam.identity.application.service.GetRoleUsersUseCase;
import cc.ivera.iam.identity.application.service.ListRolesUseCase;
import cc.ivera.iam.identity.application.service.UnbindUserRoleUseCase;
import cc.ivera.iam.identity.application.service.UpdateRoleMenusUseCase;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.interfaces.http.dto.CreateRoleRequest;
import cc.ivera.iam.identity.interfaces.http.dto.RoleDto;
import cc.ivera.iam.identity.interfaces.http.dto.RoleResponse;
import cc.ivera.iam.identity.interfaces.http.dto.UpdateRoleMenusRequest;
import cc.ivera.iam.identity.interfaces.http.dto.UserDetailDto;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class RoleController {

    private final CreateRoleUseCase createRoleUseCase;
    private final BindUserRoleUseCase bindUserRoleUseCase;
    private final ListRolesUseCase listRolesUseCase;
    private final GetRoleMenusUseCase getRoleMenusUseCase;
    private final UpdateRoleMenusUseCase updateRoleMenusUseCase;
    private final EnableRoleUseCase enableRoleUseCase;
    private final DisableRoleUseCase disableRoleUseCase;
    private final DeleteRoleUseCase deleteRoleUseCase;
    private final GetRoleUsersUseCase getRoleUsersUseCase;
    private final UnbindUserRoleUseCase unbindUserRoleUseCase;
    private final UserRepository userRepository;

    public RoleController(
            CreateRoleUseCase createRoleUseCase,
            BindUserRoleUseCase bindUserRoleUseCase) {
        this(createRoleUseCase, bindUserRoleUseCase, null, null, null, null, null, null, null, null, null);
    }

    public RoleController(
            CreateRoleUseCase createRoleUseCase,
            BindUserRoleUseCase bindUserRoleUseCase,
            ListRolesUseCase listRolesUseCase) {
        this(createRoleUseCase, bindUserRoleUseCase, listRolesUseCase, null, null, null, null, null, null, null, null);
    }

    public RoleController(
            CreateRoleUseCase createRoleUseCase,
            BindUserRoleUseCase bindUserRoleUseCase,
            ListRolesUseCase listRolesUseCase,
            GetRoleMenusUseCase getRoleMenusUseCase,
            UpdateRoleMenusUseCase updateRoleMenusUseCase) {
        this(createRoleUseCase, bindUserRoleUseCase, listRolesUseCase, getRoleMenusUseCase, updateRoleMenusUseCase, null, null, null, null, null, null);
    }

    public RoleController(
            CreateRoleUseCase createRoleUseCase,
            BindUserRoleUseCase bindUserRoleUseCase,
            ListRolesUseCase listRolesUseCase,
            GetRoleMenusUseCase getRoleMenusUseCase,
            UpdateRoleMenusUseCase updateRoleMenusUseCase,
            EnableRoleUseCase enableRoleUseCase,
            DisableRoleUseCase disableRoleUseCase,
            DeleteRoleUseCase deleteRoleUseCase) {
        this(createRoleUseCase, bindUserRoleUseCase, listRolesUseCase, getRoleMenusUseCase, updateRoleMenusUseCase, enableRoleUseCase, disableRoleUseCase, deleteRoleUseCase, null, null, null);
    }

    @Autowired
    public RoleController(
            CreateRoleUseCase createRoleUseCase,
            BindUserRoleUseCase bindUserRoleUseCase,
            ListRolesUseCase listRolesUseCase,
            GetRoleMenusUseCase getRoleMenusUseCase,
            UpdateRoleMenusUseCase updateRoleMenusUseCase,
            EnableRoleUseCase enableRoleUseCase,
            DisableRoleUseCase disableRoleUseCase,
            DeleteRoleUseCase deleteRoleUseCase,
            GetRoleUsersUseCase getRoleUsersUseCase,
            UnbindUserRoleUseCase unbindUserRoleUseCase,
            UserRepository userRepository) {
        this.createRoleUseCase = createRoleUseCase;
        this.bindUserRoleUseCase = bindUserRoleUseCase;
        this.listRolesUseCase = listRolesUseCase;
        this.getRoleMenusUseCase = getRoleMenusUseCase;
        this.updateRoleMenusUseCase = updateRoleMenusUseCase;
        this.enableRoleUseCase = enableRoleUseCase;
        this.disableRoleUseCase = disableRoleUseCase;
        this.deleteRoleUseCase = deleteRoleUseCase;
        this.getRoleUsersUseCase = getRoleUsersUseCase;
        this.unbindUserRoleUseCase = unbindUserRoleUseCase;
        this.userRepository = userRepository;
    }

    private boolean isPlatformAdmin(Long tenantId, Long userId) {
        return tenantId != null && tenantId > 0
                && userId != null && userId > 0
                && userRepository != null
                && userRepository.isPlatformAdmin(tenantId, userId);
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(SecurityException.class)
    public ResponseEntity<ApiResponse<Void>> handleSecurityException(SecurityException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("IAM_PERMISSION_DENIED", ex.getMessage(), UUID.randomUUID().toString()));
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

    private long resolveStrictTenantId(HttpServletRequest httpRequest, Long headerTenantId, Long queryTenantId) {
        long tenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        if (TrustedRequestContextResolver.current(httpRequest).isPresent() && queryTenantId != null) {
            TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        }
        return tenantId;
    }

    private Long resolveTenantIdForList(
            HttpServletRequest httpRequest, Long headerTenantId, Long headerUserId, Long queryTenantId) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        if (isPlatformAdmin(callerTenantId, callerUserId)) {
            return (queryTenantId != null && queryTenantId > 0) ? queryTenantId : callerTenantId;
        }
        if (TrustedRequestContextResolver.current(httpRequest).isPresent() && queryTenantId != null) {
            TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        }
        return callerTenantId;
    }

    @GetMapping("/roles")
    @RequirePermission(resource = "role", operation = "read")
    public ResponseEntity<ApiResponse<List<RoleDto>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        if (listRolesUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of(), traceId));
        }
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        boolean isSuperAdmin = isPlatformAdmin(callerTenantId, callerUserId);
        List<Role> roles;
        if (isSuperAdmin) {
            long targetTenantId = (queryTenantId != null && queryTenantId > 0) ? queryTenantId : callerTenantId;
            roles = listRolesUseCase.listRoles(targetTenantId);
        } else {
            if (TrustedRequestContextResolver.current(httpRequest).isPresent() && queryTenantId != null) {
                TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
            }
            roles = listRolesUseCase.listRoles(callerTenantId, callerUserId);
        }
        List<RoleDto> dtos = roles.stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @PostMapping("/roles")
    @RequirePermission(resource = "role", operation = "create")
    public ResponseEntity<ApiResponse<RoleResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @Valid @RequestBody CreateRoleRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        String traceId = UUID.randomUUID().toString();
        var command = new CreateRoleCommand(
                tenantId,
                request.roleCode(),
                request.roleName(),
                request.description(),
                traceId,
                callerUserId);
        var result = createRoleUseCase.create(command);
        var response = new RoleResponse(result.roleId(), result.status(), result.version());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(response, traceId));
    }

    @PutMapping("/users/{userId}/roles/{roleId}")
    @RequirePermission(resource = "role", operation = "bind")
    public ResponseEntity<Void> bindUserRole(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            @PathVariable long roleId,
            @Valid @RequestBody(required = false) BindUserRoleRequest request,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        String traceId = UUID.randomUUID().toString();
        long version = (request != null && request.version() != null) ? request.version() : 0L;
        Instant expireAt = request != null ? request.expireAt() : null;
        var command = new BindUserRoleCommand(callerTenantId, userId, roleId, version, traceId, callerUserId, expireAt);
        bindUserRoleUseCase.bind(command);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/{userId}/roles")
    @RequirePermission(resource = "role", operation = "read")
    public ResponseEntity<ApiResponse<List<RoleDto>>> getUserRoles(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            HttpServletRequest httpRequest) {
        Long tenantId = resolveTenantIdForList(httpRequest, headerTenantId, headerUserId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (listRolesUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of(), traceId));
        }
        List<Role> roles = listRolesUseCase.listRolesByUser(tenantId, userId);
        List<RoleDto> dtos = roles.stream().map(this::toDto).toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/roles/{roleId}/menus")
    @RequirePermission(resource = "role", operation = "read")
    public ResponseEntity<ApiResponse<List<String>>> getRoleMenus(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            HttpServletRequest httpRequest) {
        long tenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (getRoleMenusUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of(), traceId));
        }
        List<Long> menuIds = getRoleMenusUseCase.getRoleMenus(tenantId, roleId);
        List<String> stringIds = menuIds.stream().map(String::valueOf).toList();
        return ResponseEntity.ok(ApiResponse.ok(stringIds, traceId));
    }

    @PutMapping("/roles/{roleId}/menus")
    @RequirePermission(resource = "role", operation = "update-menus")
    public ResponseEntity<ApiResponse<Void>> updateRoleMenus(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            @Valid @RequestBody UpdateRoleMenusRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (updateRoleMenusUseCase != null) {
            List<Long> menuIds = (request != null && request.menuIds() != null) ? request.menuIds() : List.of();
            updateRoleMenusUseCase.updateRoleMenus(tenantId, roleId, menuIds);
        }
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/roles/{roleId}/enable")
    @RequirePermission(resource = "role", operation = "enable")
    public ResponseEntity<ApiResponse<RoleDto>> enable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            @Valid @RequestBody(required = false) VersionRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (enableRoleUseCase == null) {
            throw new UnsupportedOperationException("enable role not supported");
        }
        Long v = request != null ? request.version() : null;
        Role role = enableRoleUseCase.enable(tenantId, roleId, v);
        return ResponseEntity.ok(ApiResponse.ok(toDto(role), traceId));
    }

    @PostMapping("/roles/{roleId}/disable")
    @RequirePermission(resource = "role", operation = "disable")
    public ResponseEntity<ApiResponse<RoleDto>> disable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            @Valid @RequestBody(required = false) VersionRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        String traceId = UUID.randomUUID().toString();
        if (disableRoleUseCase == null) {
            throw new UnsupportedOperationException("disable role not supported");
        }
        Long v = request != null ? request.version() : null;
        Role role = disableRoleUseCase.disable(tenantId, callerUserId, roleId, v);
        return ResponseEntity.ok(ApiResponse.ok(toDto(role), traceId));
    }

    @DeleteMapping("/roles/{roleId}")
    @RequirePermission(resource = "role", operation = "delete")
    public ResponseEntity<ApiResponse<Void>> delete(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            @RequestParam(value = "version", required = false) Long version,
            HttpServletRequest httpRequest) {
        long tenantId = resolveStrictTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        String traceId = UUID.randomUUID().toString();
        if (deleteRoleUseCase == null) {
            throw new UnsupportedOperationException("delete role not supported");
        }
        deleteRoleUseCase.delete(tenantId, callerUserId, roleId, version);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @GetMapping("/roles/{roleId}/users")
    @RequirePermission(resource = "role", operation = "read")
    public ResponseEntity<ApiResponse<List<UserDetailDto>>> getRoleUsers(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            HttpServletRequest httpRequest) {
        Long tenantId = resolveTenantIdForList(httpRequest, headerTenantId, headerUserId, queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (getRoleUsersUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of(), traceId));
        }
        List<User> users = getRoleUsersUseCase.getUsersByRoleId(tenantId, roleId);
        List<UserDetailDto> dtos = users.stream().map(this::toUserDetailDto).toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @DeleteMapping("/roles/{roleId}/users/{userId}")
    @RequirePermission(resource = "role", operation = "unbind")
    public ResponseEntity<ApiResponse<Void>> unbindUserRole(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long roleId,
            @PathVariable long userId,
            HttpServletRequest httpRequest) {
        long callerTenantId = resolveCallerTenantId(httpRequest, headerTenantId, queryTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        if (!isPlatformAdmin(callerTenantId, callerUserId)
                && TrustedRequestContextResolver.current(httpRequest).isPresent()
                && queryTenantId != null) {
            TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        }
        String traceId = UUID.randomUUID().toString();
        if (unbindUserRoleUseCase != null) {
            unbindUserRoleUseCase.unbind(callerTenantId, callerUserId, userId, roleId);
        }
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @DeleteMapping("/users/{userId}/roles/{roleId}")
    @RequirePermission(resource = "role", operation = "unbind")
    public ResponseEntity<ApiResponse<Void>> unbindUserRoleAlias(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @PathVariable long userId,
            @PathVariable long roleId,
            HttpServletRequest httpRequest) {
        return unbindUserRole(headerTenantId, headerUserId, queryTenantId, roleId, userId, httpRequest);
    }

    private UserDetailDto toUserDetailDto(User user) {
        if (user == null) {
            return null;
        }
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
                user.updatedAt());
    }

    private RoleDto toDto(Role r) {
        if (r == null) {
            return null;
        }
        return new RoleDto(
                String.valueOf(r.id()),
                String.valueOf(r.tenantId()),
                r.roleCode(),
                r.roleName(),
                r.description(),
                r.status().name(),
                r.version(),
                r.priority(),
                r.createdAt());
    }

    public record VersionRequest(@NotNull Long version) {
    }

    /** DEF-176 ②: JIT time-bounded role assignment request (backward-compatible with VersionRequest). */
    public record BindUserRoleRequest(Long version, Instant expireAt) {
    }
}
