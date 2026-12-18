package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.identity.application.service.AssignTenantMenusUseCase;
import cc.ivera.iam.identity.application.service.ManagePlatformMenuCatalogUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantGovernanceConfigUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantOffboardingUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantPackageUseCase;
import cc.ivera.iam.identity.application.service.SyncTenantPackageUseCase;
import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.TenantOffboardingJob;
import cc.ivera.iam.identity.domain.model.TenantPolicy;
import cc.ivera.iam.identity.domain.model.TenantQuota;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Platform control plane endpoints for master menu catalog, tenant menu packages,
 * and cross-tenant menu entitlement assignment (SPEC 48 §16.4.3).
 */
@RestController
@RequestMapping("/admin/v1/platform")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class PlatformGovernanceController {

    private final PlatformAdminGuard platformAdminGuard;
    private final ManagePlatformMenuCatalogUseCase menuCatalogUseCase;
    private final ManageTenantPackageUseCase tenantPackageUseCase;
    private final AssignTenantMenusUseCase assignTenantMenusUseCase;
    private final SyncTenantPackageUseCase syncTenantPackageUseCase;
    private final ManageTenantGovernanceConfigUseCase governanceConfigUseCase;
    private final ManageTenantOffboardingUseCase offboardingUseCase;

    public PlatformGovernanceController(
            PlatformAdminGuard platformAdminGuard,
            ManagePlatformMenuCatalogUseCase menuCatalogUseCase,
            ManageTenantPackageUseCase tenantPackageUseCase,
            AssignTenantMenusUseCase assignTenantMenusUseCase) {
        this(platformAdminGuard, menuCatalogUseCase, tenantPackageUseCase, assignTenantMenusUseCase, null, null, null);
    }

    @Autowired
    public PlatformGovernanceController(
            PlatformAdminGuard platformAdminGuard,
            ManagePlatformMenuCatalogUseCase menuCatalogUseCase,
            ManageTenantPackageUseCase tenantPackageUseCase,
            AssignTenantMenusUseCase assignTenantMenusUseCase,
            SyncTenantPackageUseCase syncTenantPackageUseCase,
            ManageTenantGovernanceConfigUseCase governanceConfigUseCase,
            ManageTenantOffboardingUseCase offboardingUseCase) {
        this.platformAdminGuard = Objects.requireNonNull(platformAdminGuard);
        this.menuCatalogUseCase = Objects.requireNonNull(menuCatalogUseCase);
        this.tenantPackageUseCase = Objects.requireNonNull(tenantPackageUseCase);
        this.assignTenantMenusUseCase = Objects.requireNonNull(assignTenantMenusUseCase);
        this.syncTenantPackageUseCase = syncTenantPackageUseCase;
        this.governanceConfigUseCase = governanceConfigUseCase;
        this.offboardingUseCase = offboardingUseCase;
    }

    @GetMapping("/menu-catalog/tree")
    @RequirePermission(resource = "platform-menu-catalog", operation = "read")
    public ResponseEntity<ApiResponse<List<PlatformMenuTreeDto>>> menuCatalogTree(
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "status", required = false) String status,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        MenuScope parsedScope = (scope == null || scope.isBlank()) ? null : MenuScope.valueOf(scope.trim().toUpperCase());
        List<PlatformMenu> flat = menuCatalogUseCase.list(parsedScope, status);
        return ResponseEntity.ok(ApiResponse.ok(buildMenuTree(flat), UUID.randomUUID().toString()));
    }

    @PostMapping("/menu-catalog")
    @RequirePermission(resource = "platform-menu-catalog", operation = "create")
    public ResponseEntity<ApiResponse<PlatformMenuDto>> createPlatformMenu(
            @Valid @RequestBody CreatePlatformMenuRequest request,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        PlatformMenu created = menuCatalogUseCase.create(new ManagePlatformMenuCatalogUseCase.CreatePlatformMenuCommand(
                request.parentId(),
                request.menuKey(),
                request.menuType(),
                request.menuScope(),
                request.title(),
                request.path(),
                request.component(),
                request.icon(),
                request.sortOrder() == null ? 0 : request.sortOrder(),
                request.permissionCode(),
                request.permissionCodesJson(),
                request.visible() == null || request.visible()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(PlatformMenuDto.from(created), UUID.randomUUID().toString()));
    }

    @GetMapping("/tenant-packages")
    @RequirePermission(resource = "platform-package", operation = "read")
    public ResponseEntity<ApiResponse<List<TenantPackageDto>>> listPackages(HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        List<TenantPackageDto> list = tenantPackageUseCase.listPackages().stream()
                .map(TenantPackageDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(list, UUID.randomUUID().toString()));
    }

    @PostMapping("/tenant-packages")
    @RequirePermission(resource = "platform-package", operation = "create")
    public ResponseEntity<ApiResponse<TenantPackageDto>> createPackage(
            @Valid @RequestBody CreateTenantPackageRequest request,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        var created = tenantPackageUseCase.createPackage(new ManageTenantPackageUseCase.CreatePackageCommand(
                request.packageCode(),
                request.packageName(),
                request.description(),
                request.defaultMaxUsers() == null ? 50 : request.defaultMaxUsers(),
                request.defaultMaxStorageBytes() == null ? 10_737_418_240L : request.defaultMaxStorageBytes(),
                request.platformMenuIds() == null ? List.of() : request.platformMenuIds()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(TenantPackageDto.from(created), UUID.randomUUID().toString()));
    }

    @PutMapping("/tenant-packages/{packageId}")
    @RequirePermission(resource = "platform-package", operation = "update")
    public ResponseEntity<ApiResponse<TenantPackageDto>> updatePackage(
            @PathVariable long packageId,
            @Valid @RequestBody UpdateTenantPackageRequest request,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        var updated = tenantPackageUseCase.updatePackage(new ManageTenantPackageUseCase.UpdatePackageCommand(
                packageId,
                request.version(),
                request.packageName(),
                request.description(),
                request.defaultMaxUsers() == null ? 50 : request.defaultMaxUsers(),
                request.defaultMaxStorageBytes() == null ? 10_737_418_240L : request.defaultMaxStorageBytes(),
                request.status(),
                request.platformMenuIds() == null ? List.of() : request.platformMenuIds()));
        return ResponseEntity.ok(ApiResponse.ok(TenantPackageDto.from(updated), UUID.randomUUID().toString()));
    }

    @PostMapping("/tenant-packages/{packageId}/sync")
    @RequirePermission(resource = "platform-package", operation = "sync")
    public ResponseEntity<ApiResponse<SyncTenantPackageResponse>> syncPackage(
            @PathVariable long packageId,
            @Valid @RequestBody SyncTenantPackageRequest request,
            HttpServletRequest httpRequest) {
        var actor = platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (syncTenantPackageUseCase == null) {
            throw new IllegalStateException("SyncTenantPackageUseCase is not configured");
        }
        var result = syncTenantPackageUseCase.sync(new SyncTenantPackageUseCase.SyncPackageCommand(
                actor.tenantId(),
                actor.userId(),
                packageId,
                request.dryRun() == null || request.dryRun(),
                request.syncTenantAdminMenus() == null || request.syncTenantAdminMenus(),
                request.reason()));
        return ResponseEntity.ok(ApiResponse.ok(SyncTenantPackageResponse.from(result), UUID.randomUUID().toString()));
    }

    @GetMapping("/tenants/{tenantId}/governance-config")
    @RequirePermission(resource = "platform-tenant", operation = "read")
    public ResponseEntity<ApiResponse<TenantGovernanceConfigDto>> getTenantGovernanceConfig(
            @PathVariable long tenantId,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (governanceConfigUseCase == null) {
            throw new IllegalStateException("ManageTenantGovernanceConfigUseCase is not configured");
        }
        var view = governanceConfigUseCase.get(tenantId);
        return ResponseEntity.ok(ApiResponse.ok(TenantGovernanceConfigDto.from(view), UUID.randomUUID().toString()));
    }

    @PutMapping("/tenants/{tenantId}/governance-config")
    @RequirePermission(resource = "platform-tenant", operation = "update")
    public ResponseEntity<ApiResponse<TenantGovernanceConfigDto>> updateTenantGovernanceConfig(
            @PathVariable long tenantId,
            @Valid @RequestBody UpdateTenantGovernanceConfigRequest request,
            HttpServletRequest httpRequest) {
        var actor = platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (governanceConfigUseCase == null) {
            throw new IllegalStateException("ManageTenantGovernanceConfigUseCase is not configured");
        }
        var updated = governanceConfigUseCase.update(new ManageTenantGovernanceConfigUseCase.UpdateGovernanceConfigCommand(
                actor.tenantId(),
                actor.userId(),
                tenantId,
                request.minPasswordLength(),
                request.requirePasswordComplexity(),
                request.maxLoginFailures(),
                request.lockoutMinutes(),
                request.sessionTtlMinutes(),
                request.mfaRequired(),
                request.allowedIpCidrs(),
                request.brandName(),
                request.brandLogoUrl(),
                request.maxUsers(),
                request.maxRoles(),
                request.maxStorageBytes(),
                request.rateLimitRps()));
        return ResponseEntity.ok(ApiResponse.ok(TenantGovernanceConfigDto.from(updated), UUID.randomUUID().toString()));
    }

    @GetMapping("/tenants/{tenantId}/offboarding")
    @RequirePermission(resource = "platform-tenant", operation = "read")
    public ResponseEntity<ApiResponse<TenantOffboardingJobDto>> getTenantOffboarding(
            @PathVariable long tenantId,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (offboardingUseCase == null) {
            throw new IllegalStateException("ManageTenantOffboardingUseCase is not configured");
        }
        TenantOffboardingJobDto dto = offboardingUseCase.getLatest(tenantId)
                .map(TenantOffboardingJobDto::from)
                .orElse(null);
        return ResponseEntity.ok(ApiResponse.ok(dto, UUID.randomUUID().toString()));
    }

    @PostMapping("/tenants/{tenantId}/offboarding")
    @RequirePermission(resource = "platform-tenant", operation = "disable")
    public ResponseEntity<ApiResponse<TenantOffboardingJobDto>> initiateTenantOffboarding(
            @PathVariable long tenantId,
            @Valid @RequestBody InitiateOffboardingRequest request,
            HttpServletRequest httpRequest) {
        var actor = platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (offboardingUseCase == null) {
            throw new IllegalStateException("ManageTenantOffboardingUseCase is not configured");
        }
        var job = offboardingUseCase.initiate(new ManageTenantOffboardingUseCase.InitiateOffboardingCommand(
                actor.tenantId(), actor.userId(), tenantId, request.coolingDays(), request.reason()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(TenantOffboardingJobDto.from(job), UUID.randomUUID().toString()));
    }

    @PostMapping("/tenants/{tenantId}/offboarding/cancel")
    @RequirePermission(resource = "platform-tenant", operation = "update")
    public ResponseEntity<ApiResponse<TenantOffboardingJobDto>> cancelTenantOffboarding(
            @PathVariable long tenantId,
            @Valid @RequestBody CancelOffboardingRequest request,
            HttpServletRequest httpRequest) {
        var actor = platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (offboardingUseCase == null) {
            throw new IllegalStateException("ManageTenantOffboardingUseCase is not configured");
        }
        var job = offboardingUseCase.cancel(new ManageTenantOffboardingUseCase.CancelOffboardingCommand(
                actor.tenantId(), actor.userId(), tenantId, request.reason()));
        return ResponseEntity.ok(ApiResponse.ok(TenantOffboardingJobDto.from(job), UUID.randomUUID().toString()));
    }

    @PostMapping("/tenants/{tenantId}/offboarding/finalize")
    @RequirePermission(resource = "platform-tenant", operation = "disable")
    public ResponseEntity<ApiResponse<TenantOffboardingJobDto>> finalizeTenantOffboarding(
            @PathVariable long tenantId,
            @Valid @RequestBody FinalizeOffboardingRequest request,
            HttpServletRequest httpRequest) {
        var actor = platformAdminGuard.requirePlatformAdmin(httpRequest);
        if (offboardingUseCase == null) {
            throw new IllegalStateException("ManageTenantOffboardingUseCase is not configured");
        }
        var job = offboardingUseCase.finalizeErasure(new ManageTenantOffboardingUseCase.FinalizeErasureCommand(
                actor.tenantId(), actor.userId(), tenantId, request.confirmTenantCode(), request.reason()));
        return ResponseEntity.ok(ApiResponse.ok(TenantOffboardingJobDto.from(job), UUID.randomUUID().toString()));
    }

    @GetMapping("/tenants/{tenantId}/menus")
    @RequirePermission(resource = "platform-tenant", operation = "read")
    public ResponseEntity<ApiResponse<TenantMenuEntitlementViewDto>> getTenantMenus(
            @PathVariable long tenantId,
            HttpServletRequest httpRequest) {
        platformAdminGuard.requirePlatformAdmin(httpRequest);
        var view = assignTenantMenusUseCase.getTenantMenuView(tenantId);
        return ResponseEntity.ok(ApiResponse.ok(TenantMenuEntitlementViewDto.from(view), UUID.randomUUID().toString()));
    }

    @PutMapping("/tenants/{tenantId}/menus")
    @RequirePermission(resource = "platform-tenant", operation = "assign-menus")
    public ResponseEntity<ApiResponse<AssignTenantMenusResponse>> assignTenantMenus(
            @PathVariable long tenantId,
            @Valid @RequestBody AssignTenantMenusRequest request,
            HttpServletRequest httpRequest) {
        var actor = platformAdminGuard.requirePlatformAdmin(httpRequest);
        var result = assignTenantMenusUseCase.assign(new AssignTenantMenusUseCase.AssignTenantMenusCommand(
                actor.tenantId(),
                actor.userId(),
                tenantId,
                request.entitlementVersion(),
                request.entitlementMode(),
                request.packageId(),
                request.platformMenuIds(),
                request.syncTenantAdminMenus() == null || request.syncTenantAdminMenus(),
                request.reason()));
        return ResponseEntity.ok(ApiResponse.ok(AssignTenantMenusResponse.from(result), UUID.randomUUID().toString()));
    }

    static List<PlatformMenuTreeDto> buildMenuTree(List<PlatformMenu> flat) {
        Map<Long, List<PlatformMenu>> byParent = new LinkedHashMap<>();
        Map<Long, PlatformMenu> byId = new LinkedHashMap<>();
        for (PlatformMenu m : flat) {
            byId.put(m.id(), m);
        }
        List<PlatformMenu> roots = new ArrayList<>();
        for (PlatformMenu m : flat) {
            if (m.parentId() == null || !byId.containsKey(m.parentId())) {
                roots.add(m);
            } else {
                byParent.computeIfAbsent(m.parentId(), k -> new ArrayList<>()).add(m);
            }
        }
        return roots.stream().map(r -> toTreeNode(r, byParent)).toList();
    }

    private static PlatformMenuTreeDto toTreeNode(PlatformMenu node, Map<Long, List<PlatformMenu>> byParent) {
        List<PlatformMenuTreeDto> children = byParent.getOrDefault(node.id(), List.of()).stream()
                .map(c -> toTreeNode(c, byParent))
                .toList();
        return new PlatformMenuTreeDto(
                String.valueOf(node.id()),
                node.parentId() == null ? null : String.valueOf(node.parentId()),
                node.menuKey(),
                node.menuType(),
                node.menuScope().name(),
                node.title(),
                node.path(),
                node.icon(),
                node.sortOrder(),
                node.permissionCode(),
                node.status(),
                node.visible(),
                children);
    }

    public record CreatePlatformMenuRequest(
            @Positive Long parentId,
            @NotBlank @Size(max = 64) String menuKey,
            @NotBlank String menuType,
            @NotNull MenuScope menuScope,
            @NotBlank @Size(max = 128) String title,
            @Size(max = 256) String path,
            @Size(max = 128) String component,
            @Size(max = 64) String icon,
            Integer sortOrder,
            @Size(max = 64) String permissionCode,
            String permissionCodesJson,
            Boolean visible) {
    }

    public record CreateTenantPackageRequest(
            @NotBlank @Size(max = 64) String packageCode,
            @NotBlank @Size(max = 128) String packageName,
            @Size(max = 500) String description,
            @Positive Integer defaultMaxUsers,
            @Positive Long defaultMaxStorageBytes,
            List<@Positive Long> platformMenuIds) {
    }

    public record UpdateTenantPackageRequest(
            @NotNull Long version,
            @NotBlank @Size(max = 128) String packageName,
            @Size(max = 500) String description,
            @Positive Integer defaultMaxUsers,
            @Positive Long defaultMaxStorageBytes,
            String status,
            List<@Positive Long> platformMenuIds) {
    }

    public record AssignTenantMenusRequest(
            @NotNull Long entitlementVersion,
            @NotNull EntitlementMode entitlementMode,
            @Positive Long packageId,
            List<@Positive Long> platformMenuIds,
            Boolean syncTenantAdminMenus,
            @Size(max = 200) String reason) {
    }

    public record PlatformMenuDto(
            String id,
            String parentId,
            String menuKey,
            String menuType,
            String menuScope,
            String title,
            String path,
            String icon,
            int sortOrder,
            String permissionCode,
            String status,
            boolean visible,
            @NumericLong long version) {
        static PlatformMenuDto from(PlatformMenu m) {
            return new PlatformMenuDto(
                    String.valueOf(m.id()),
                    m.parentId() == null ? null : String.valueOf(m.parentId()),
                    m.menuKey(),
                    m.menuType(),
                    m.menuScope().name(),
                    m.title(),
                    m.path(),
                    m.icon(),
                    m.sortOrder(),
                    m.permissionCode(),
                    m.status(),
                    m.visible(),
                    m.version());
        }
    }

    public record PlatformMenuTreeDto(
            String id,
            String parentId,
            String menuKey,
            String menuType,
            String menuScope,
            String title,
            String path,
            String icon,
            int sortOrder,
            String permissionCode,
            String status,
            boolean visible,
            List<PlatformMenuTreeDto> children) {
    }

    public record TenantPackageDto(
            String id,
            String packageCode,
            String packageName,
            String description,
            int defaultMaxUsers,
            @NumericLong long defaultMaxStorageBytes,
            String status,
            @NumericLong long version,
            List<String> platformMenuIds,
            @NumericLong long boundTenantCount,
            Instant createdAt,
            Instant updatedAt) {
        static TenantPackageDto from(ManageTenantPackageUseCase.PackageSummary summary) {
            var pkg = summary.tenantPackage();
            return new TenantPackageDto(
                    String.valueOf(pkg.id()),
                    pkg.packageCode(),
                    pkg.packageName(),
                    pkg.description(),
                    pkg.defaultMaxUsers(),
                    pkg.defaultMaxStorageBytes(),
                    pkg.status(),
                    pkg.version(),
                    summary.platformMenuIds().stream().map(String::valueOf).toList(),
                    summary.boundTenantCount(),
                    pkg.createdAt(),
                    pkg.updatedAt());
        }
    }

    public record TenantMenuEntitlementViewDto(
            String tenantId,
            String tenantCode,
            String tenantName,
            String packageId,
            String entitlementMode,
            @NumericLong long entitlementVersion,
            List<PlatformMenuTreeDto> assignableMenuTree,
            List<String> entitledPlatformMenuIds,
            List<String> tenantAdminPlatformMenuIds) {
        static TenantMenuEntitlementViewDto from(AssignTenantMenusUseCase.TenantMenuView view) {
            return new TenantMenuEntitlementViewDto(
                    String.valueOf(view.tenantId()),
                    view.tenantCode(),
                    view.tenantName(),
                    view.packageId() == null ? null : String.valueOf(view.packageId()),
                    view.entitlementMode().name(),
                    view.entitlementVersion(),
                    buildMenuTree(view.assignableCatalog()),
                    view.entitledPlatformMenuIds().stream().map(String::valueOf).toList(),
                    view.tenantAdminPlatformMenuIds().stream().map(String::valueOf).toList());
        }
    }

    public record AssignTenantMenusResponse(
            String tenantId,
            String entitlementMode,
            String packageId,
            @NumericLong long entitlementVersion,
            int effectiveMenuCount,
            List<String> addedMenuIds,
            List<String> removedMenuIds,
            int prunedRoleMenuCount,
            int prunedApiPermissionCount,
            boolean tenantAdminSynced) {
        static AssignTenantMenusResponse from(AssignTenantMenusUseCase.AssignResult r) {
            return new AssignTenantMenusResponse(
                    String.valueOf(r.tenantId()),
                    r.entitlementMode().name(),
                    r.packageId() == null ? null : String.valueOf(r.packageId()),
                    r.entitlementVersion(),
                    r.effectiveMenuCount(),
                    r.addedMenuIds().stream().map(String::valueOf).toList(),
                    r.removedMenuIds().stream().map(String::valueOf).toList(),
                    r.prunedRoleMenuCount(),
                    r.prunedApiPermissionCount(),
                    r.tenantAdminSynced());
        }
    }

    public record SyncTenantPackageRequest(
            Boolean dryRun,
            Boolean syncTenantAdminMenus,
            @Size(max = 200) String reason) {
    }

    public record SyncTenantPackageDetailDto(
            String tenantId,
            String tenantCode,
            int addedCount,
            int removedCount,
            int prunedRoleMenuCount,
            int prunedApiPermissionCount,
            String status) {
    }

    public record SyncTenantPackageResponse(
            String packageId,
            String packageCode,
            boolean dryRun,
            int boundTenantCount,
            int affectedTenantCount,
            int syncedTenantCount,
            int unchangedTenantCount,
            int totalAddedCount,
            int totalRemovedCount,
            int totalPrunedRoleMenuCount,
            int totalPrunedApiPermissionCount,
            List<SyncTenantPackageDetailDto> details) {
        static SyncTenantPackageResponse from(SyncTenantPackageUseCase.SyncPackageResult r) {
            return new SyncTenantPackageResponse(
                    String.valueOf(r.packageId()),
                    r.packageCode(),
                    r.dryRun(),
                    r.boundTenantCount(),
                    r.affectedTenantCount(),
                    r.syncedTenantCount(),
                    r.unchangedTenantCount(),
                    r.totalAddedCount(),
                    r.totalRemovedCount(),
                    r.totalPrunedRoleMenuCount(),
                    r.totalPrunedApiPermissionCount(),
                    r.details().stream()
                            .map(d -> new SyncTenantPackageDetailDto(
                                    String.valueOf(d.tenantId()),
                                    d.tenantCode(),
                                    d.addedCount(),
                                    d.removedCount(),
                                    d.prunedRoleMenuCount(),
                                    d.prunedApiPermissionCount(),
                                    d.status()))
                            .toList());
        }
    }

    public record UpdateTenantGovernanceConfigRequest(
            Integer minPasswordLength,
            Boolean requirePasswordComplexity,
            Integer maxLoginFailures,
            Integer lockoutMinutes,
            Integer sessionTtlMinutes,
            Boolean mfaRequired,
            @Size(max = 1024) String allowedIpCidrs,
            @Size(max = 128) String brandName,
            @Size(max = 512) String brandLogoUrl,
            Integer maxUsers,
            Integer maxRoles,
            Long maxStorageBytes,
            Integer rateLimitRps) {
    }

    public record TenantPolicyDto(
            int minPasswordLength,
            boolean requirePasswordComplexity,
            int maxLoginFailures,
            int lockoutMinutes,
            int sessionTtlMinutes,
            boolean mfaRequired,
            String allowedIpCidrs,
            String brandName,
            String brandLogoUrl,
            @NumericLong long version) {
        static TenantPolicyDto from(TenantPolicy p) {
            return new TenantPolicyDto(
                    p.minPasswordLength(),
                    p.requirePasswordComplexity(),
                    p.maxLoginFailures(),
                    p.lockoutMinutes(),
                    p.sessionTtlMinutes(),
                    p.mfaRequired(),
                    p.allowedIpCidrs(),
                    p.brandName(),
                    p.brandLogoUrl(),
                    p.version());
        }
    }

    public record TenantQuotaDto(
            int maxUsers,
            int maxRoles,
            @NumericLong long maxStorageBytes,
            int rateLimitRps,
            @NumericLong long version) {
        static TenantQuotaDto from(TenantQuota q) {
            return new TenantQuotaDto(
                    q.maxUsers(),
                    q.maxRoles(),
                    q.maxStorageBytes(),
                    q.rateLimitRps(),
                    q.version());
        }
    }

    public record TenantGovernanceConfigDto(
            String tenantId,
            String tenantCode,
            String tenantName,
            TenantPolicyDto policy,
            TenantQuotaDto quota,
            @NumericLong long usedUsers,
            @NumericLong long usedRoles) {
        static TenantGovernanceConfigDto from(ManageTenantGovernanceConfigUseCase.GovernanceConfigView v) {
            return new TenantGovernanceConfigDto(
                    String.valueOf(v.tenantId()),
                    v.tenantCode(),
                    v.tenantName(),
                    TenantPolicyDto.from(v.policy()),
                    TenantQuotaDto.from(v.quota()),
                    v.usedUsers(),
                    v.usedRoles());
        }
    }

    public record InitiateOffboardingRequest(
            Integer coolingDays,
            @NotBlank @Size(max = 500) String reason) {
    }

    public record CancelOffboardingRequest(@Size(max = 500) String reason) {
    }

    public record FinalizeOffboardingRequest(
            @NotBlank @Size(max = 64) String confirmTenantCode,
            @Size(max = 500) String reason) {
    }

    public record TenantOffboardingJobDto(
            String id,
            String tenantId,
            String status,
            String reason,
            int coolingDays,
            Instant coolingEndsAt,
            String exportSnapshotJson,
            String requestedBy,
            String erasedBy,
            @NumericLong long version,
            Instant createdAt,
            Instant updatedAt) {
        static TenantOffboardingJobDto from(TenantOffboardingJob j) {
            return new TenantOffboardingJobDto(
                    String.valueOf(j.id()),
                    String.valueOf(j.tenantId()),
                    j.status(),
                    j.reason(),
                    j.coolingDays(),
                    j.coolingEndsAt(),
                    j.exportSnapshotJson(),
                    String.valueOf(j.requestedBy()),
                    j.erasedBy() == null ? null : String.valueOf(j.erasedBy()),
                    j.version(),
                    j.createdAt(),
                    j.updatedAt());
        }
    }
}
