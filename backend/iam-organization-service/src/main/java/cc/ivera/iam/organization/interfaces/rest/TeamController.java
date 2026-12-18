package cc.ivera.iam.organization.interfaces.rest;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.organization.application.command.AddTeamMemberCommand;
import cc.ivera.iam.organization.application.command.AssignTeamRoleCommand;
import cc.ivera.iam.organization.application.command.CreateTeamCommand;
import cc.ivera.iam.organization.application.command.CreateTeamRoleCommand;
import cc.ivera.iam.organization.application.command.MoveTeamCommand;
import cc.ivera.iam.organization.application.command.RemoveTeamMemberCommand;
import cc.ivera.iam.organization.application.service.AddTeamMemberUseCase;
import cc.ivera.iam.organization.application.service.AssignTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateTeamUseCase;
import cc.ivera.iam.organization.application.service.ListTeamRolesUseCase;
import cc.ivera.iam.organization.application.service.ListTeamsUseCase;
import cc.ivera.iam.organization.application.service.MoveTeamUseCase;
import cc.ivera.iam.organization.application.service.RemoveTeamMemberUseCase;
import cc.ivera.iam.organization.interfaces.rest.dto.CreateTeamRequest;
import cc.ivera.iam.organization.interfaces.rest.dto.CreateTeamRoleRequest;
import cc.ivera.iam.organization.interfaces.rest.dto.EntityResponse;
import cc.ivera.iam.organization.interfaces.rest.dto.MoveTeamRequest;
import cc.ivera.iam.organization.interfaces.rest.dto.TeamDto;
import cc.ivera.iam.organization.interfaces.rest.dto.TeamRoleDto;
import cc.ivera.iam.organization.interfaces.rest.dto.VersionCommand;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/teams")
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class TeamController {

    private final CreateTeamUseCase createTeamUseCase;
    private final MoveTeamUseCase moveTeamUseCase;
    private final AddTeamMemberUseCase addTeamMemberUseCase;
    private final RemoveTeamMemberUseCase removeTeamMemberUseCase;
    private final CreateTeamRoleUseCase createTeamRoleUseCase;
    private final AssignTeamRoleUseCase assignTeamRoleUseCase;
    private final ListTeamsUseCase listTeamsUseCase;
    private final ListTeamRolesUseCase listTeamRolesUseCase;

    public TeamController(
            CreateTeamUseCase createTeamUseCase,
            MoveTeamUseCase moveTeamUseCase,
            AddTeamMemberUseCase addTeamMemberUseCase,
            RemoveTeamMemberUseCase removeTeamMemberUseCase,
            CreateTeamRoleUseCase createTeamRoleUseCase,
            AssignTeamRoleUseCase assignTeamRoleUseCase) {
        this(createTeamUseCase, moveTeamUseCase, addTeamMemberUseCase, removeTeamMemberUseCase,
                createTeamRoleUseCase, assignTeamRoleUseCase, null, null);
    }

    public TeamController(
            CreateTeamUseCase createTeamUseCase,
            MoveTeamUseCase moveTeamUseCase,
            AddTeamMemberUseCase addTeamMemberUseCase,
            RemoveTeamMemberUseCase removeTeamMemberUseCase,
            CreateTeamRoleUseCase createTeamRoleUseCase,
            AssignTeamRoleUseCase assignTeamRoleUseCase,
            ListTeamsUseCase listTeamsUseCase,
            ListTeamRolesUseCase listTeamRolesUseCase) {
        this.createTeamUseCase = createTeamUseCase;
        this.moveTeamUseCase = moveTeamUseCase;
        this.addTeamMemberUseCase = addTeamMemberUseCase;
        this.removeTeamMemberUseCase = removeTeamMemberUseCase;
        this.createTeamRoleUseCase = createTeamRoleUseCase;
        this.assignTeamRoleUseCase = assignTeamRoleUseCase;
        this.listTeamsUseCase = listTeamsUseCase;
        this.listTeamRolesUseCase = listTeamRolesUseCase;
    }

    /** DEF-178 / DEF-181: persistent listing of teams within the current tenant. */
    @GetMapping
    @RequirePermission(resource = "team", operation = "read")
    public ResponseEntity<ApiResponse<List<TeamDto>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<TeamDto> teams = listTeamsUseCase == null
                ? List.of()
                : listTeamsUseCase.list(tenantId).stream().map(TeamDto::fromDomain).toList();
        return ResponseEntity.ok(ApiResponse.ok(teams, traceId));
    }

    /** DEF-178: persistent listing of team roles under a specific team. */
    @GetMapping("/{teamId}/roles")
    @RequirePermission(resource = "team", operation = "read")
    public ResponseEntity<ApiResponse<List<TeamRoleDto>>> listRoles(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long teamId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<TeamRoleDto> roles = listTeamRolesUseCase == null
                ? List.of()
                : listTeamRolesUseCase.list(tenantId, teamId).stream().map(TeamRoleDto::fromDomain).toList();
        return ResponseEntity.ok(ApiResponse.ok(roles, traceId));
    }

    @PostMapping
    @RequirePermission(resource = "team", operation = "create")
    public ResponseEntity<ApiResponse<EntityResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateTeamRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new CreateTeamCommand(
                tenantId,
                request.organizationId(),
                request.parentTeamId(),
                request.teamCode(),
                request.teamName(),
                traceId);
        var result = createTeamUseCase.create(command);
        var response = new EntityResponse(result.teamId(), result.version(), result.status().name());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(response, traceId));
    }

    @PostMapping("/{teamId}/move")
    @RequirePermission(resource = "team", operation = "move")
    public ResponseEntity<ApiResponse<EntityResponse>> move(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long teamId,
            @Valid @RequestBody MoveTeamRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new MoveTeamCommand(
                tenantId,
                teamId,
                request.newParentTeamId(),
                request.version(),
                traceId);
        var result = moveTeamUseCase.move(command);
        var response = new EntityResponse(result.teamId(), result.version(), result.status().name());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PutMapping("/{teamId}/members/{userId}")
    @RequirePermission(resource = "team", operation = "add-member")
    public ResponseEntity<Void> addMember(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long teamId,
            @PathVariable long userId,
            @Valid @RequestBody VersionCommand request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new AddTeamMemberCommand(tenantId, teamId, userId, traceId);
        addTeamMemberUseCase.add(command);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{teamId}/members/{userId}")
    @RequirePermission(resource = "team", operation = "remove-member")
    public ResponseEntity<Void> removeMember(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long teamId,
            @PathVariable long userId,
            @RequestHeader("If-Match-Version") long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new RemoveTeamMemberCommand(tenantId, teamId, userId, version, traceId);
        removeTeamMemberUseCase.remove(command);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{teamId}/roles")
    @RequirePermission(resource = "team", operation = "create-role")
    public ResponseEntity<ApiResponse<EntityResponse>> createRole(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long teamId,
            @Valid @RequestBody CreateTeamRoleRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new CreateTeamRoleCommand(
                tenantId, teamId, request.roleCode(), request.roleName(), request.description(), traceId);
        var result = createTeamRoleUseCase.create(command);
        var response = new EntityResponse(result.teamRoleId(), result.version(), result.status().name());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(response, traceId));
    }

    @PutMapping("/{teamId}/members/{userId}/roles/{roleId}")
    @RequirePermission(resource = "team", operation = "assign-role")
    public ResponseEntity<Void> assignRole(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long teamId,
            @PathVariable long userId,
            @PathVariable long roleId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new AssignTeamRoleCommand(tenantId, teamId, userId, roleId, traceId);
        assignTeamRoleUseCase.assign(command);
        return ResponseEntity.noContent().build();
    }
}
