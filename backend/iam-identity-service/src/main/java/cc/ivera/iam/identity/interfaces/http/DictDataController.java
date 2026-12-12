package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.identity.application.service.DictDataUseCase;
import cc.ivera.iam.identity.domain.model.DictData;
import cc.ivera.iam.identity.domain.model.DictStatus;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.interfaces.http.dto.CreateDictDataRequest;
import cc.ivera.iam.identity.interfaces.http.dto.DictDataDto;
import cc.ivera.iam.identity.interfaces.http.dto.PageResponse;
import cc.ivera.iam.identity.interfaces.http.dto.UpdateDictDataRequest;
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
@RequestMapping("/admin/v1/dicts/data")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class DictDataController {

    private final DictDataUseCase dictDataUseCase;

    public DictDataController(DictDataUseCase dictDataUseCase) {
        this.dictDataUseCase = Objects.requireNonNull(dictDataUseCase);
    }

    @GetMapping
    @RequirePermission(resource = "dict", operation = "read")
    public ResponseEntity<ApiResponse<PageResponse<DictDataDto>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "dictType", required = false) String dictType,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = dictDataUseCase.list(tenantId, dictType, keyword, status, page, pageSize);
        List<DictDataDto> dtos = result.items().stream().map(this::toDto).toList();
        var pageResponse = new PageResponse<>(dtos, result.total(), result.page(), result.pageSize());
        return ResponseEntity.ok(ApiResponse.ok(pageResponse, traceId));
    }

    @GetMapping("/type/{dictType}")
    @RequirePermission(resource = "dict", operation = "read")
    public ResponseEntity<ApiResponse<List<DictDataDto>>> listByType(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable String dictType,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<DictData> items = dictDataUseCase.getByType(tenantId, dictType);
        List<DictDataDto> dtos = items.stream().map(this::toDto).toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/{id}")
    @RequirePermission(resource = "dict", operation = "read")
    public ResponseEntity<ApiResponse<DictDataDto>> get(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        return dictDataUseCase.getById(tenantId, id)
                .map(d -> ResponseEntity.ok(ApiResponse.ok(toDto(d), traceId)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    @RequirePermission(resource = "dict", operation = "create")
    public ResponseEntity<ApiResponse<DictDataDto>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateDictDataRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        DictStatus status = request.status() != null && !request.status().isBlank()
                ? DictStatus.valueOf(request.status().trim().toUpperCase())
                : DictStatus.ACTIVE;
        DictData created = dictDataUseCase.create(
                tenantId,
                request.dictType(),
                request.dictLabel(),
                request.dictValue(),
                request.sortOrder() != null ? request.sortOrder() : 0,
                status,
                request.cssTag(),
                Boolean.TRUE.equals(request.isDefault()),
                request.description()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(toDto(created), traceId));
    }

    @PutMapping("/{id}")
    @RequirePermission(resource = "dict", operation = "update")
    public ResponseEntity<ApiResponse<DictDataDto>> update(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long id,
            @Valid @RequestBody UpdateDictDataRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        DictStatus status = request.status() != null && !request.status().isBlank()
                ? DictStatus.valueOf(request.status().trim().toUpperCase())
                : null;
        DictData updated = dictDataUseCase.update(
                tenantId,
                id,
                request.dictLabel(),
                request.dictValue(),
                request.sortOrder() != null ? request.sortOrder() : 0,
                status,
                request.cssTag(),
                Boolean.TRUE.equals(request.isDefault()),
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
        dictDataUseCase.delete(tenantId, id);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    private DictDataDto toDto(DictData d) {
        return new DictDataDto(
                d.id(),
                d.tenantId(),
                d.dictType(),
                d.dictLabel(),
                d.dictValue(),
                d.sortOrder(),
                d.status().name(),
                d.cssTag(),
                d.isDefault(),
                d.description(),
                d.version(),
                d.createdAt(),
                d.updatedAt()
        );
    }
}
