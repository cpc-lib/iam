package cc.ivera.iam.organization.interfaces.rest;

import cc.ivera.iam.organization.application.command.CreateOrganizationCommand;
import cc.ivera.iam.organization.application.service.CreateOrganizationUseCase;
import cc.ivera.iam.organization.application.service.DeleteOrganizationUseCase;
import cc.ivera.iam.organization.application.service.DisableOrganizationUseCase;
import cc.ivera.iam.organization.application.service.EnableOrganizationUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationDetailUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationTreeUseCase;
import cc.ivera.iam.organization.application.service.ListOrganizationMembersUseCase;
import cc.ivera.iam.organization.application.service.UpdateOrganizationUseCase;
import cc.ivera.iam.organization.domain.model.DepartmentMember;
import cc.ivera.iam.organization.domain.model.DepartmentNode;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.organization.interfaces.rest.dto.CreateOrganizationRequest;
import cc.ivera.iam.organization.interfaces.rest.dto.DepartmentMemberDto;
import cc.ivera.iam.organization.interfaces.rest.dto.DepartmentNodeDto;
import cc.ivera.iam.organization.interfaces.rest.dto.EntityResponse;
import cc.ivera.iam.organization.interfaces.rest.dto.UpdateOrganizationRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/organizations")
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class OrganizationController {

    private final CreateOrganizationUseCase createOrganizationUseCase;
    private final GetOrganizationTreeUseCase getOrganizationTreeUseCase;
    private final GetOrganizationDetailUseCase getOrganizationDetailUseCase;
    private final UpdateOrganizationUseCase updateOrganizationUseCase;
    private final DisableOrganizationUseCase disableOrganizationUseCase;
    private final EnableOrganizationUseCase enableOrganizationUseCase;
    private final ListOrganizationMembersUseCase listOrganizationMembersUseCase;
    private final DeleteOrganizationUseCase deleteOrganizationUseCase;

    public OrganizationController(
            CreateOrganizationUseCase createOrganizationUseCase,
            GetOrganizationTreeUseCase getOrganizationTreeUseCase,
            GetOrganizationDetailUseCase getOrganizationDetailUseCase,
            UpdateOrganizationUseCase updateOrganizationUseCase,
            DisableOrganizationUseCase disableOrganizationUseCase,
            EnableOrganizationUseCase enableOrganizationUseCase,
            ListOrganizationMembersUseCase listOrganizationMembersUseCase) {
        this(createOrganizationUseCase, getOrganizationTreeUseCase, getOrganizationDetailUseCase,
                updateOrganizationUseCase, disableOrganizationUseCase, enableOrganizationUseCase,
                listOrganizationMembersUseCase, null);
    }

    public OrganizationController(
            CreateOrganizationUseCase createOrganizationUseCase,
            GetOrganizationTreeUseCase getOrganizationTreeUseCase,
            GetOrganizationDetailUseCase getOrganizationDetailUseCase,
            UpdateOrganizationUseCase updateOrganizationUseCase,
            DisableOrganizationUseCase disableOrganizationUseCase,
            EnableOrganizationUseCase enableOrganizationUseCase,
            ListOrganizationMembersUseCase listOrganizationMembersUseCase,
            DeleteOrganizationUseCase deleteOrganizationUseCase) {
        this.createOrganizationUseCase = Objects.requireNonNull(createOrganizationUseCase);
        this.getOrganizationTreeUseCase = Objects.requireNonNull(getOrganizationTreeUseCase);
        this.getOrganizationDetailUseCase = Objects.requireNonNull(getOrganizationDetailUseCase);
        this.updateOrganizationUseCase = Objects.requireNonNull(updateOrganizationUseCase);
        this.disableOrganizationUseCase = Objects.requireNonNull(disableOrganizationUseCase);
        this.enableOrganizationUseCase = Objects.requireNonNull(enableOrganizationUseCase);
        this.listOrganizationMembersUseCase = Objects.requireNonNull(listOrganizationMembersUseCase);
        this.deleteOrganizationUseCase = deleteOrganizationUseCase;
    }

    @PostMapping
    @RequirePermission(resource = "organization", operation = "create")
    public ResponseEntity<ApiResponse<EntityResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateOrganizationRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new CreateOrganizationCommand(
                tenantId,
                request.orgCode(),
                request.orgName(),
                request.parentId(),
                request.leaderUserId(),
                traceId);
        var result = createOrganizationUseCase.create(command);
        var response = new EntityResponse(result.organizationId(), result.version(), result.status().name());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(response, traceId));
    }

    @GetMapping
    @RequirePermission(resource = "organization", operation = "read")
    public ResponseEntity<ApiResponse<List<DepartmentNodeDto>>> listTree(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<DepartmentNode> tree = getOrganizationTreeUseCase.getTree(tenantId);
        List<DepartmentNodeDto> dtos = tree.stream().map(this::toDto).toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/tree")
    @RequirePermission(resource = "organization", operation = "read")
    public ResponseEntity<ApiResponse<List<DepartmentNodeDto>>> getTree(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        return listTree(headerTenantId, httpRequest);
    }

    @GetMapping("/{id}")
    @RequirePermission(resource = "organization", operation = "read")
    public ResponseEntity<ApiResponse<DepartmentNodeDto>> getDetail(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        return getOrganizationDetailUseCase.getDetail(tenantId, id)
                .map(node -> ResponseEntity.ok(ApiResponse.ok(toDto(node), traceId)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    @RequirePermission(resource = "organization", operation = "update")
    public ResponseEntity<ApiResponse<EntityResponse>> update(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @Valid @RequestBody UpdateOrganizationRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        Organization updated = updateOrganizationUseCase.update(
                tenantId,
                id,
                request.orgCode(),
                request.orgName(),
                request.parentId(),
                request.leaderUserId(),
                request.version());
        var response = new EntityResponse(updated.id(), updated.version(), updated.status().name());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PostMapping("/{id}/disable")
    @RequirePermission(resource = "organization", operation = "disable")
    public ResponseEntity<ApiResponse<EntityResponse>> disable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @Valid @RequestBody VersionCommand request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        Organization updated = disableOrganizationUseCase.disable(tenantId, id, request.version());
        var response = new EntityResponse(updated.id(), updated.version(), updated.status().name());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PostMapping("/{id}/enable")
    @RequirePermission(resource = "organization", operation = "enable")
    public ResponseEntity<ApiResponse<EntityResponse>> enable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @Valid @RequestBody VersionCommand request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        Organization updated = enableOrganizationUseCase.enable(tenantId, id, request.version());
        var response = new EntityResponse(updated.id(), updated.version(), updated.status().name());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(resource = "organization", operation = "delete")
    public ResponseEntity<ApiResponse<Void>> delete(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @RequestParam(value = "version", defaultValue = "0") long version,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        if (deleteOrganizationUseCase == null) {
            throw new UnsupportedOperationException("delete organization not configured");
        }
        deleteOrganizationUseCase.delete(tenantId, id, version);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @GetMapping("/{id}/members")
    @RequirePermission(resource = "organization", operation = "read")
    public ResponseEntity<ApiResponse<List<DepartmentMemberDto>>> listMembers(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @RequestParam(value = "includeSecondary", defaultValue = "true") boolean includeSecondary,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<DepartmentMember> members = listOrganizationMembersUseCase.listMembers(tenantId, id, includeSecondary);
        List<DepartmentMemberDto> dtos = members.stream()
                .map(m -> new DepartmentMemberDto(
                        m.assignmentId(),
                        m.userId(),
                        m.username(),
                        m.displayName(),
                        m.email(),
                        m.phone(),
                        m.status(),
                        m.departmentId(),
                        m.positionId(),
                        m.positionName(),
                        m.assignmentType(),
                        m.primary(),
                        m.effectiveFrom(),
                        m.effectiveTo(),
                        m.joinedAt()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    private DepartmentNodeDto toDto(DepartmentNode node) {
        List<DepartmentNodeDto> childDtos = node.children() == null
                ? List.of()
                : node.children().stream().map(this::toDto).toList();
        return new DepartmentNodeDto(
                node.id(),
                node.orgCode(),
                node.orgName(),
                node.parentId(),
                node.leaderUserId(),
                node.materializedPath(),
                node.depth(),
                node.status().name(),
                node.version(),
                node.memberCount(),
                node.createdAt(),
                node.updatedAt(),
                childDtos);
    }
}
