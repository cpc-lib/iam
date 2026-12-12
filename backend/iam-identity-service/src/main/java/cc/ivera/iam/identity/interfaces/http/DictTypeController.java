package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.identity.application.service.DictTypeUseCase;
import cc.ivera.iam.identity.domain.model.DictStatus;
import cc.ivera.iam.identity.domain.model.DictType;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.interfaces.http.dto.CreateDictTypeRequest;
import cc.ivera.iam.identity.interfaces.http.dto.DictTypeDto;
import cc.ivera.iam.identity.interfaces.http.dto.PageResponse;
import cc.ivera.iam.identity.interfaces.http.dto.UpdateDictTypeRequest;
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
@RequestMapping("/admin/v1/dicts/types")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class DictTypeController {

    private final DictTypeUseCase dictTypeUseCase;

    public DictTypeController(DictTypeUseCase dictTypeUseCase) {
        this.dictTypeUseCase = Objects.requireNonNull(dictTypeUseCase);
    }

    @GetMapping
    @RequirePermission(resource = "dict", operation = "read")
    public ResponseEntity<ApiResponse<PageResponse<DictTypeDto>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = dictTypeUseCase.list(tenantId, keyword, status, page, pageSize);
        List<DictTypeDto> dtos = result.items().stream().map(this::toDto).toList();
        var pageResponse = new PageResponse<>(dtos, result.total(), result.page(), result.pageSize());
        return ResponseEntity.ok(ApiResponse.ok(pageResponse, traceId));
    }

    @GetMapping("/{id}")
    @RequirePermission(resource = "dict", operation = "read")
    public ResponseEntity<ApiResponse<DictTypeDto>> get(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        return dictTypeUseCase.getById(tenantId, id)
                .map(t -> ResponseEntity.ok(ApiResponse.ok(toDto(t), traceId)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    @RequirePermission(resource = "dict", operation = "create")
    public ResponseEntity<ApiResponse<DictTypeDto>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateDictTypeRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        DictStatus status = request.status() != null && !request.status().isBlank()
                ? DictStatus.valueOf(request.status().trim().toUpperCase())
                : DictStatus.ACTIVE;
        DictType created = dictTypeUseCase.create(
                tenantId,
                request.dictType(),
                request.dictName(),
                status,
                request.description()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(toDto(created), traceId));
    }

    @PutMapping("/{id}")
    @RequirePermission(resource = "dict", operation = "update")
    public ResponseEntity<ApiResponse<DictTypeDto>> update(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @Valid @RequestBody UpdateDictTypeRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        DictStatus status = request.status() != null && !request.status().isBlank()
                ? DictStatus.valueOf(request.status().trim().toUpperCase())
                : null;
        DictType updated = dictTypeUseCase.update(
                tenantId,
                id,
                request.dictName(),
                status,
                request.description(),
                request.version()
        );
        return ResponseEntity.ok(ApiResponse.ok(toDto(updated), traceId));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(resource = "dict", operation = "delete")
    public ResponseEntity<ApiResponse<Void>> delete(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        dictTypeUseCase.delete(tenantId, id);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    private DictTypeDto toDto(DictType t) {
        return new DictTypeDto(
                t.id(),
                t.tenantId(),
                t.dictType(),
                t.dictName(),
                t.status().name(),
                t.description(),
                t.version(),
                t.createdAt(),
                t.updatedAt()
        );
    }
}
