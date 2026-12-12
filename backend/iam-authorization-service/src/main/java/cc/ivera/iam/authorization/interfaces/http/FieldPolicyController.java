package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.CreateFieldPolicyUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.CreateFieldPolicyRequest;
import cc.ivera.iam.authorization.interfaces.http.dto.EntityResponse;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/field-policies")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class FieldPolicyController {

    private final CreateFieldPolicyUseCase createFieldPolicyUseCase;

    public FieldPolicyController(CreateFieldPolicyUseCase createFieldPolicyUseCase) {
        this.createFieldPolicyUseCase = createFieldPolicyUseCase;
    }

    @PostMapping
    @RequirePermission(resource = "field-policy", operation = "create")
    public ResponseEntity<ApiResponse<EntityResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateFieldPolicyRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = createFieldPolicyUseCase.create(
                tenantId, request.resourceId(), request.operationId(), request.fieldId(),
                request.readable(), request.writable(), request.hidden(),
                request.maskStrategyId(), request.priority());
        var response = new EntityResponse(result.id(), result.version(), result.status());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(response, traceId));
    }
}
