package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.identity.application.command.TenantBootstrapCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.DisableTenantUseCase;
import cc.ivera.iam.identity.application.service.EnableTenantUseCase;
import cc.ivera.iam.identity.application.service.ListTenantsUseCase;
import cc.ivera.iam.identity.application.service.TenantBootstrapUseCase;
import cc.ivera.iam.identity.application.service.UpdateTenantUseCase;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.interfaces.http.dto.TenantBootstrapRequest;
import cc.ivera.iam.identity.interfaces.http.dto.TenantBootstrapResponse;
import cc.ivera.iam.identity.interfaces.http.dto.TenantDto;
import cc.ivera.iam.identity.interfaces.http.dto.UpdateTenantRequest;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/tenants")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class TenantController {

    private final TenantBootstrapUseCase tenantBootstrapUseCase;
    private final ListTenantsUseCase listTenantsUseCase;
    private final EnableTenantUseCase enableTenantUseCase;
    private final DisableTenantUseCase disableTenantUseCase;
    private final UpdateTenantUseCase updateTenantUseCase;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private String bootstrapToken = "";

    @Value("${iam.identity.bootstrap-token:}")
    void setBootstrapToken(String bootstrapToken) {
        this.bootstrapToken = bootstrapToken == null ? "" : bootstrapToken;
    }

    public TenantController(TenantBootstrapUseCase tenantBootstrapUseCase) {
        this(tenantBootstrapUseCase, null, null, null, null, null, null);
    }

    public TenantController(
            TenantBootstrapUseCase tenantBootstrapUseCase,
            ListTenantsUseCase listTenantsUseCase,
            EnableTenantUseCase enableTenantUseCase,
            DisableTenantUseCase disableTenantUseCase,
            UpdateTenantUseCase updateTenantUseCase,
            TenantRepository tenantRepository) {
        this(tenantBootstrapUseCase, listTenantsUseCase, enableTenantUseCase,
                disableTenantUseCase, updateTenantUseCase, tenantRepository, null);
    }

    public TenantController(
            TenantBootstrapUseCase tenantBootstrapUseCase,
            ListTenantsUseCase listTenantsUseCase,
            EnableTenantUseCase enableTenantUseCase,
            DisableTenantUseCase disableTenantUseCase,
            UpdateTenantUseCase updateTenantUseCase,
            TenantRepository tenantRepository,
            UserRepository userRepository) {
        this.tenantBootstrapUseCase = tenantBootstrapUseCase;
        this.listTenantsUseCase = listTenantsUseCase;
        this.enableTenantUseCase = enableTenantUseCase;
        this.disableTenantUseCase = disableTenantUseCase;
        this.updateTenantUseCase = updateTenantUseCase;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
    }

    private void enforceTenantAccessBoundary(HttpServletRequest httpRequest, long targetTenantId) {
        TrustedRequestContextResolver.current(httpRequest).ifPresent(ctx -> {
            if (ctx.tenantId() == targetTenantId) {
                return;
            }
            boolean isPlatformAdmin = userRepository != null
                    && userRepository.isPlatformAdmin(ctx.tenantId(), ctx.subjectId());
            if (!isPlatformAdmin) {
                throw new TrustedContextViolationException(
                        "IAM_TENANT_CONTEXT_MISMATCH",
                        "Non-platform administrator cannot access or mutate another tenant");
            }
        });
    }

    private Long resolveCallerUserId(HttpServletRequest httpRequest) {
        return TrustedRequestContextResolver.current(httpRequest)
                .map(ctx -> ctx.subjectId())
                .orElse(null);
    }

    @GetMapping
    @RequirePermission(resource = "tenant", operation = "read")
    public ResponseEntity<ApiResponse<List<TenantDto>>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) String status,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        if (listTenantsUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of(), traceId));
        }
        List<Tenant> tenants = listTenantsUseCase.listTenants(keyword, status);
        var trustedOpt = TrustedRequestContextResolver.current(httpRequest);
        if (trustedOpt.isPresent()) {
            var ctx = trustedOpt.get();
            boolean isPlatformAdmin = userRepository != null
                    && userRepository.isPlatformAdmin(ctx.tenantId(), ctx.subjectId());
            if (!isPlatformAdmin) {
                tenants = tenants.stream().filter(t -> t.id() == ctx.tenantId()).toList();
            }
        }
        List<TenantDto> dtos = tenants.stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/{tenantId}")
    @RequirePermission(resource = "tenant", operation = "read")
    public ResponseEntity<ApiResponse<TenantDto>> getById(
            @PathVariable("tenantId") long tenantId,
            HttpServletRequest httpRequest) {
        enforceTenantAccessBoundary(httpRequest, tenantId);
        String traceId = UUID.randomUUID().toString();
        if (tenantRepository == null) {
            return ResponseEntity.notFound().build();
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("租户不存在: " + tenantId));
        return ResponseEntity.ok(ApiResponse.ok(toDto(tenant), traceId));
    }

    @PutMapping("/{tenantId}")
    @RequirePermission(resource = "tenant", operation = "update")
    public ResponseEntity<ApiResponse<Void>> update(
            @PathVariable("tenantId") long tenantId,
            @Valid @RequestBody UpdateTenantRequest request,
            HttpServletRequest httpRequest) {
        enforceTenantAccessBoundary(httpRequest, tenantId);
        String traceId = UUID.randomUUID().toString();
        if (updateTenantUseCase != null) {
            updateTenantUseCase.updateTenantName(tenantId, request.tenantName());
        }
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/{tenantId}/enable")
    @RequirePermission(resource = "tenant", operation = "enable")
    public ResponseEntity<ApiResponse<Void>> enable(
            @PathVariable("tenantId") long tenantId,
            HttpServletRequest httpRequest) {
        enforceTenantAccessBoundary(httpRequest, tenantId);
        String traceId = UUID.randomUUID().toString();
        if (enableTenantUseCase != null) {
            enableTenantUseCase.enableTenant(tenantId, resolveCallerUserId(httpRequest));
        }
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/{tenantId}/disable")
    @RequirePermission(resource = "tenant", operation = "disable")
    public ResponseEntity<ApiResponse<Void>> disable(
            @PathVariable("tenantId") long tenantId,
            HttpServletRequest httpRequest) {
        enforceTenantAccessBoundary(httpRequest, tenantId);
        String traceId = UUID.randomUUID().toString();
        if (disableTenantUseCase != null) {
            disableTenantUseCase.disableTenant(tenantId, resolveCallerUserId(httpRequest));
        }
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/bootstrap")
    public ResponseEntity<ApiResponse<TenantBootstrapResponse>> bootstrap(
            @Valid @RequestBody TenantBootstrapRequest request,
            @RequestHeader(value = "X-IAM-Bootstrap-Token", required = false) String presentedBootstrapToken,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        String traceId = UUID.randomUUID().toString();
        if (!BootstrapTokenVerifier.matches(bootstrapToken, presentedBootstrapToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(
                            "IAM_BOOTSTRAP_TOKEN_REQUIRED",
                            "A valid X-IAM-Bootstrap-Token header is required",
                            traceId));
        }
        return doBootstrap(request, traceId);
    }

    /**
     * DEF-180：管理端创建租户走正常平台鉴权（可信委托上下文 + 平台管理员角色 +
     * {@code tenant:create} PEP 校验），不再要求浏览器表单携带基础设施引导令牌；
     * {@code X-IAM-Bootstrap-Token} 仅保留给无人值守 CLI/CI 冷启动。
     */
    @PostMapping
    @RequirePermission(resource = "tenant", operation = "create")
    public ResponseEntity<ApiResponse<TenantBootstrapResponse>> createTenant(
            @Valid @RequestBody TenantBootstrapRequest request,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        var context = TrustedRequestContextResolver.current(httpRequest)
                .orElseThrow(() -> new TrustedContextViolationException(
                        "IAM_TENANT_CONTEXT_REQUIRED",
                        "Trusted delegation context is required to create tenants"));
        boolean isPlatformAdmin = userRepository != null
                && userRepository.isPlatformAdmin(context.tenantId(), context.subjectId());
        if (!isPlatformAdmin) {
            throw new TrustedContextViolationException(
                    "IAM_PERMISSION_DENIED",
                    "Only platform administrators can create tenants");
        }
        return doBootstrap(request, traceId);
    }

    private ResponseEntity<ApiResponse<TenantBootstrapResponse>> doBootstrap(
            TenantBootstrapRequest request, String traceId) {
        var command = new TenantBootstrapCommand(
                request.tenantCode(),
                request.tenantName(),
                request.initialAdmin().identityType(),
                request.initialAdmin().identity(),
                request.initialAdmin().displayName(),
                request.initialAdmin().initialPassword(),
                traceId);
        var result = tenantBootstrapUseCase.bootstrap(command);
        var response = new TenantBootstrapResponse(result.tenantId(), result.status(), result.operationId());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.accepted(response, traceId));
    }

    private TenantDto toDto(Tenant t) {
        return new TenantDto(
                String.valueOf(t.id()),
                t.tenantCode(),
                t.tenantName(),
                t.status().name(),
                t.version(),
                t.createdAt(),
                t.updatedAt());
    }
}
