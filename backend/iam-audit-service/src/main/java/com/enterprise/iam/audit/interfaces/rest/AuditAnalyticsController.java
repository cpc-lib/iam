package com.enterprise.iam.audit.interfaces.rest;

import com.enterprise.iam.audit.application.command.AuditArchiveExportCommand;
import com.enterprise.iam.audit.application.service.AuditAnalyticsUseCase;
import com.enterprise.iam.audit.application.service.AuditArchiveExportUseCase;
import com.enterprise.iam.audit.domain.model.AuditAnalyticsSummary;
import com.enterprise.iam.audit.domain.model.AuditArchiveExportSummary;
import com.enterprise.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import com.enterprise.iam.audit.domain.model.AuditArchiveWindowExceededException;
import com.enterprise.iam.audit.domain.model.AuditBucketCount;
import com.enterprise.iam.audit.interfaces.rest.dto.ApiResponse;
import com.enterprise.iam.observability.trace.TraceContextConstants;
import com.enterprise.iam.security.delegation.TrustedContextViolationException;
import com.enterprise.iam.security.delegation.TrustedRequestContextResolver;
import com.enterprise.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/audit")
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
public class AuditAnalyticsController {

    private final AuditAnalyticsUseCase analyticsUseCase;
    private final AuditArchiveExportUseCase archiveExportUseCase;

    public AuditAnalyticsController(
            AuditAnalyticsUseCase analyticsUseCase,
            AuditArchiveExportUseCase archiveExportUseCase) {
        this.analyticsUseCase = analyticsUseCase;
        this.archiveExportUseCase = archiveExportUseCase;
    }

    @GetMapping("/analytics/summary")
    @RequirePermission(resource = "audit-analytics", operation = "read")
    public ResponseEntity<ApiResponse<AuditAnalyticsSummaryResponse>> getSummary(
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(
                httpRequest, headerTenantId != null ? headerTenantId : tenantId);
        AuditAnalyticsSummary summary = analyticsUseCase.summarize(resolvedTenantId);
        return ResponseEntity.ok(ApiResponse.ok(
                new AuditAnalyticsSummaryResponse(
                        String.valueOf(summary.tenantId()),
                        summary.totalEvents(),
                        summary.allowCount(),
                        summary.denyCount(),
                        summary.highRiskEventCount(),
                        summary.actionDistribution(),
                        summary.resourceDistribution(),
                        summary.topActions(),
                        summary.topResources(),
                        summary.olapEngine()),
                traceId));
    }

    @PostMapping("/archive-export")
    @RequirePermission(resource = "audit-analytics", operation = "archive-export")
    public ResponseEntity<ApiResponse<AuditArchiveExportResponse>> exportArchive(
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            HttpServletRequest httpRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(
                httpRequest, headerTenantId != null ? headerTenantId : tenantId);
        Instant toInstant = (to != null) ? to : Instant.now();
        Instant fromInstant = (from != null) ? from : toInstant.minusSeconds(86_400);
        AuditArchiveExportSummary summary = archiveExportUseCase.export(
                new AuditArchiveExportCommand(resolvedTenantId, fromInstant, toInstant));
        return ResponseEntity.ok(ApiResponse.ok(
                new AuditArchiveExportResponse(
                        String.valueOf(summary.tenantId()),
                        summary.exportedCount(),
                        summary.storageTarget(),
                        summary.olapEngine(),
                        summary.exportedAt()),
                traceId));
    }

    @ExceptionHandler(AuditArchiveNotConfiguredException.class)
    public ResponseEntity<ApiResponse<Void>> handleArchiveNotConfigured(
            AuditArchiveNotConfiguredException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error("IAM_AUDIT_ARCHIVE_NOT_CONFIGURED", TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(AuditArchiveWindowExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleArchiveWindowExceeded(
            AuditArchiveWindowExceededException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_AUDIT_ARCHIVE_WINDOW_EXCEEDED", TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(exception.errorCode(), TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", TraceContextConstants.currentTraceId()));
    }

    public record AuditAnalyticsSummaryResponse(
            String tenantId,
            long totalEvents,
            long allowCount,
            long denyCount,
            long highRiskEventCount,
            Map<String, Long> actionDistribution,
            Map<String, Long> resourceDistribution,
            List<AuditBucketCount> topActions,
            List<AuditBucketCount> topResources,
            String olapEngine) {
    }

    public record AuditArchiveExportResponse(
            String tenantId,
            long exportedCount,
            String storageTarget,
            String olapEngine,
            Instant exportedAt) {
    }
}
