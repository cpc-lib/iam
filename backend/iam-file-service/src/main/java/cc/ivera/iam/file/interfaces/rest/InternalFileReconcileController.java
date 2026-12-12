package cc.ivera.iam.file.interfaces.rest;

import cc.ivera.iam.file.application.service.QuotaReconcileUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Objects;

/**
 * Internal quota reconciliation endpoint invoked by {@code iam-job-service} (DEF-079).
 * Protected in production by {@code InternalServiceTokenFilter} ({@code /internal/**}).
 */
@RestController
@RequestMapping("/internal/v1/files")
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class InternalFileReconcileController {

    private final QuotaReconcileUseCase quotaReconcileUseCase;

    public InternalFileReconcileController(QuotaReconcileUseCase quotaReconcileUseCase) {
        this.quotaReconcileUseCase = Objects.requireNonNull(quotaReconcileUseCase);
    }

    @PostMapping("/reconcile-quotas")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> reconcileQuotas() {
        int adjusted = quotaReconcileUseCase.reconcileOnce();
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of("processed", adjusted, "converged", adjusted),
                TraceContextConstants.currentTraceId()));
    }
}
