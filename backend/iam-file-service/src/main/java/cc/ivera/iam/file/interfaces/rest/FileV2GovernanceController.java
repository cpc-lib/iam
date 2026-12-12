package cc.ivera.iam.file.interfaces.rest;

import cc.ivera.iam.file.application.model.FileResult;
import cc.ivera.iam.file.application.service.FileWatermarkAndDlpUseCase;
import cc.ivera.iam.file.domain.model.FileDlpInspectionResult;
import cc.ivera.iam.file.domain.model.FileDrDrillRecord;
import cc.ivera.iam.file.domain.model.FileWatermarkSpec;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.file.interfaces.rest.dto.FileResponse;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/files")
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileV2GovernanceController {

    private final FileWatermarkAndDlpUseCase governanceUseCase;

    public FileV2GovernanceController(FileWatermarkAndDlpUseCase governanceUseCase) {
        this.governanceUseCase = governanceUseCase;
    }

    @GetMapping("/{fileId}/watermark")
    @RequirePermission(resource = "file-governance", operation = "read")
    public ResponseEntity<ApiResponse<WatermarkResponse>> getWatermark(
            @PathVariable("fileId") long fileId,
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "userId", required = false) Long userId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = resolveTenantId(httpRequest, headerTenantId, tenantId, null);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, userId);
        FileWatermarkSpec spec = governanceUseCase.generateWatermark(resolvedTenantId, fileId, resolvedUserId, traceId);
        return ResponseEntity.ok(ApiResponse.ok(
                new WatermarkResponse(
                        String.valueOf(spec.fileId()),
                        String.valueOf(spec.tenantId()),
                        String.valueOf(spec.userId()),
                        spec.watermarkText(),
                        spec.subText(),
                        spec.opacity(),
                        spec.rotateAngle(),
                        spec.fontSize(),
                        spec.color(),
                        spec.signature(),
                        spec.issuedAt()),
                traceId));
    }

    @PostMapping("/{fileId}/inspect-dlp")
    @RequirePermission(resource = "file-governance", operation = "scan")
    public ResponseEntity<ApiResponse<DlpInspectionResponse>> inspectDlp(
            @PathVariable("fileId") long fileId,
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody(required = false) InspectDlpRequest request,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = resolveTenantId(httpRequest, headerTenantId, tenantId, request != null ? request.tenantId() : null);
        FileDlpInspectionResult result = governanceUseCase.inspectDlpAndArchiveBomb(
                resolvedTenantId,
                fileId,
                request != null ? request.compressionRatio() : null,
                request != null ? request.nestedArchiveDepth() : null,
                request != null ? request.contentSample() : null);
        return ResponseEntity.ok(ApiResponse.ok(
                new DlpInspectionResponse(
                        String.valueOf(result.fileId()),
                        String.valueOf(result.tenantId()),
                        result.dlpStatus().name(),
                        result.archiveBombDetected(),
                        result.compressionRatio(),
                        result.nestedArchiveDepth(),
                        result.matchedPatterns(),
                        result.fileStatus().name(),
                        result.inspectedAt()),
                traceId));
    }

    @PostMapping("/{fileId}/archive")
    @RequirePermission(resource = "file-governance", operation = "archive")
    public ResponseEntity<ApiResponse<FileResponse>> archive(
            @PathVariable("fileId") long fileId,
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = resolveTenantId(httpRequest, headerTenantId, tenantId, null);
        FileResult result = governanceUseCase.archiveToGlacier(resolvedTenantId, fileId);
        return ResponseEntity.ok(ApiResponse.ok(
                new FileResponse(result.fileId(), result.status(), result.scanStatus(), result.version()),
                traceId));
    }

    @PostMapping("/{fileId}/restore")
    @RequirePermission(resource = "file-governance", operation = "restore")
    public ResponseEntity<ApiResponse<FileResponse>> restore(
            @PathVariable("fileId") long fileId,
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = resolveTenantId(httpRequest, headerTenantId, tenantId, null);
        FileResult result = governanceUseCase.restoreFromGlacier(resolvedTenantId, fileId);
        return ResponseEntity.ok(ApiResponse.ok(
                new FileResponse(result.fileId(), result.status(), result.scanStatus(), result.version()),
                traceId));
    }

    @PostMapping("/dr-drills")
    @RequirePermission(resource = "file-governance", operation = "dr-drill")
    public ResponseEntity<ApiResponse<DrDrillResponse>> executeDrDrill(
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody(required = false) ExecuteDrDrillRequest request,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = resolveTenantId(httpRequest, headerTenantId, tenantId, request != null ? request.tenantId() : null);
        FileDrDrillRecord record = governanceUseCase.executeDrDrill(
                resolvedTenantId,
                request != null ? request.scenarioCode() : null,
                request != null ? request.targetRpoSeconds() : null,
                request != null ? request.actualRpoSeconds() : null,
                request != null ? request.targetRtoSeconds() : null,
                request != null ? request.actualRtoSeconds() : null,
                request != null ? request.verifiedObjects() : null);
        return ResponseEntity.ok(ApiResponse.ok(toDrDrillResponse(record), traceId));
    }

    @GetMapping("/dr-drills")
    @RequirePermission(resource = "file-governance", operation = "read")
    public ResponseEntity<ApiResponse<List<DrDrillResponse>>> listDrDrills(
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = resolveTenantId(httpRequest, headerTenantId, tenantId, null);
        List<DrDrillResponse> drills = governanceUseCase.listDrDrills(resolvedTenantId)
                .stream()
                .map(this::toDrDrillResponse)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(drills, traceId));
    }

    private DrDrillResponse toDrDrillResponse(FileDrDrillRecord r) {
        return new DrDrillResponse(
                String.valueOf(r.id()),
                String.valueOf(r.tenantId()),
                r.scenarioCode(),
                r.targetRpoSeconds(),
                r.actualRpoSeconds(),
                r.targetRtoSeconds(),
                r.actualRtoSeconds(),
                r.verifiedObjects(),
                r.status(),
                r.executedAt());
    }

    private static long resolveTenantId(
            HttpServletRequest httpRequest,
            Long headerTenantId,
            Long queryTenantId,
            Long bodyTenantId) {
        // DEF-101: Cross-check every provided tenant source against TrustedRequestContextResolver
        // so conflicting header/query/body tenantIds are explicitly rejected with 403 rather than silently ignored.
        Long primary = headerTenantId != null
                ? headerTenantId
                : (queryTenantId != null ? queryTenantId : bodyTenantId);
        long resolved = TrustedRequestContextResolver.resolveTenantId(httpRequest, primary);
        if (queryTenantId != null && queryTenantId != resolved) {
            throw new TrustedContextViolationException(
                    "IAM_TENANT_CONTEXT_MISMATCH",
                    "Query tenantId does not match trusted tenant context");
        }
        if (bodyTenantId != null && bodyTenantId != resolved) {
            throw new TrustedContextViolationException(
                    "IAM_TENANT_CONTEXT_MISMATCH",
                    "Body tenantId does not match trusted tenant context");
        }
        return resolved;
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(exception.errorCode(), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", UUID.randomUUID().toString()));
    }

    public record WatermarkResponse(
            String fileId,
            String tenantId,
            String userId,
            String watermarkText,
            String subText,
            double opacity,
            int rotateAngle,
            int fontSize,
            String color,
            String signature,
            Instant issuedAt) {
    }

    public record InspectDlpRequest(
            Long tenantId,
            Double compressionRatio,
            Integer nestedArchiveDepth,
            String contentSample) {
    }

    public record DlpInspectionResponse(
            String fileId,
            String tenantId,
            String dlpStatus,
            boolean archiveBombDetected,
            double compressionRatio,
            int nestedArchiveDepth,
            List<String> matchedPatterns,
            String fileStatus,
            Instant inspectedAt) {
    }

    public record ExecuteDrDrillRequest(
            Long tenantId,
            String scenarioCode,
            Integer targetRpoSeconds,
            Integer actualRpoSeconds,
            Integer targetRtoSeconds,
            Integer actualRtoSeconds,
            Integer verifiedObjects) {
    }

    public record DrDrillResponse(
            String id,
            String tenantId,
            String scenarioCode,
            int targetRpoSeconds,
            int actualRpoSeconds,
            int targetRtoSeconds,
            int actualRtoSeconds,
            int verifiedObjects,
            String status,
            Instant executedAt) {
    }
}
