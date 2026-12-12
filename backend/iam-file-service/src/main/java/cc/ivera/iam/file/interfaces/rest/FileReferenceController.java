package cc.ivera.iam.file.interfaces.rest;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.file.application.command.CreateFileReferenceCommand;
import cc.ivera.iam.file.application.command.DeleteFileCommand;
import cc.ivera.iam.file.application.command.FileAccessCommand;
import cc.ivera.iam.file.application.model.EntityResult;
import cc.ivera.iam.file.application.model.FileAccessResult;
import cc.ivera.iam.file.application.model.FileAggregate;
import cc.ivera.iam.file.application.model.FileResult;
import cc.ivera.iam.file.application.service.AuthorizeFileDownloadUseCase;
import cc.ivera.iam.file.application.service.AuthorizeFilePreviewUseCase;
import cc.ivera.iam.file.application.service.CreateFileReferenceUseCase;
import cc.ivera.iam.file.application.service.DeleteLogicalFileUseCase;
import cc.ivera.iam.file.application.service.ListLogicalFilesUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.file.interfaces.rest.dto.CreateFileReferenceRequest;
import cc.ivera.iam.file.interfaces.rest.dto.DeleteFileRequest;
import cc.ivera.iam.file.interfaces.rest.dto.EntityResponse;
import cc.ivera.iam.file.interfaces.rest.dto.FileAccessRequest;
import cc.ivera.iam.file.interfaces.rest.dto.FileAccessResponse;
import cc.ivera.iam.file.interfaces.rest.dto.FileResponse;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/files")
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileReferenceController {

    private final CreateFileReferenceUseCase createReferenceUseCase;
    private final AuthorizeFileDownloadUseCase downloadUseCase;
    private final AuthorizeFilePreviewUseCase previewUseCase;
    private final DeleteLogicalFileUseCase deleteUseCase;
    private final ListLogicalFilesUseCase listFilesUseCase;

    public FileReferenceController(
            CreateFileReferenceUseCase createReferenceUseCase,
            AuthorizeFileDownloadUseCase downloadUseCase,
            AuthorizeFilePreviewUseCase previewUseCase,
            DeleteLogicalFileUseCase deleteUseCase) {
        this(createReferenceUseCase, downloadUseCase, previewUseCase, deleteUseCase, null);
    }

    @Autowired
    public FileReferenceController(
            CreateFileReferenceUseCase createReferenceUseCase,
            @Qualifier("authorizeFileDownloadUseCase") AuthorizeFileDownloadUseCase downloadUseCase,
            AuthorizeFilePreviewUseCase previewUseCase,
            DeleteLogicalFileUseCase deleteUseCase,
            ListLogicalFilesUseCase listFilesUseCase) {
        this.createReferenceUseCase = createReferenceUseCase;
        this.downloadUseCase = downloadUseCase;
        this.previewUseCase = previewUseCase;
        this.deleteUseCase = deleteUseCase;
        this.listFilesUseCase = listFilesUseCase;
    }

    @GetMapping
    @RequirePermission(resource = "file", operation = "read")
    public ResponseEntity<ApiResponse<List<FileSummaryResponse>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestParam(value = "limit", required = false, defaultValue = "50") int limit,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(
                httpRequest, headerTenantId != null ? headerTenantId : queryTenantId);
        String traceId = UUID.randomUUID().toString();
        if (listFilesUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of(), traceId));
        }
        List<FileSummaryResponse> items = listFilesUseCase.list(tenantId, limit).stream()
                .map(this::toSummary)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, traceId));
    }

    @PostMapping("/{fileId}/references")
    @RequirePermission(resource = "file", operation = "create")
    public ResponseEntity<ApiResponse<EntityResponse>> createReference(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long fileId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateFileReferenceRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        int sortOrder = request.sortOrder() == null ? 0 : request.sortOrder();
        var command = new CreateFileReferenceCommand(
                tenantId,
                fileId,
                request.resourceId(),
                request.resourceInstanceKey(),
                request.referenceType(),
                request.fieldId(),
                sortOrder,
                traceId);
        EntityResult result = createReferenceUseCase.execute(command);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(new EntityResponse(result.id(), result.version(), result.status()), traceId));
    }

    @PostMapping("/{fileId}/download")
    @RequirePermission(resource = "file", operation = "download")
    public ResponseEntity<ApiResponse<FileAccessResponse>> download(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long fileId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody FileAccessRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new FileAccessCommand(
                tenantId,
                fileId,
                request.resourceId(),
                request.resourceInstanceKey(),
                request.referenceId(),
                request.requestedMode(),
                false,
                traceId);
        FileAccessResult result = downloadUseCase.execute(command);
        return ResponseEntity.ok(ApiResponse.ok(toDto(result), traceId));
    }

    @PostMapping("/{fileId}/preview")
    @RequirePermission(resource = "file", operation = "preview")
    public ResponseEntity<ApiResponse<FileAccessResponse>> preview(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long fileId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody FileAccessRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new FileAccessCommand(
                tenantId,
                fileId,
                request.resourceId(),
                request.resourceInstanceKey(),
                request.referenceId(),
                request.requestedMode(),
                true,
                traceId);
        FileAccessResult result = previewUseCase.execute(command);
        return ResponseEntity.ok(ApiResponse.ok(toDto(result), traceId));
    }

    @PostMapping("/{fileId}/delete")
    @RequirePermission(resource = "file", operation = "delete")
    public ResponseEntity<ApiResponse<FileResponse>> delete(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long fileId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody DeleteFileRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var command = new DeleteFileCommand(
                tenantId,
                fileId,
                request.version(),
                request.reason(),
                traceId);
        FileResult result = deleteUseCase.execute(command);
        return ResponseEntity.ok(ApiResponse.ok(toDto(result), traceId));
    }

    private FileAccessResponse toDto(FileAccessResult r) {
        return new FileAccessResponse(r.mode(), r.accessUrl(), r.expiresAt(), r.auditId());
    }

    private FileResponse toDto(FileResult r) {
        return new FileResponse(r.fileId(), r.status(), r.scanStatus(), r.version());
    }

    private FileSummaryResponse toSummary(FileAggregate f) {
        return new FileSummaryResponse(
                String.valueOf(f.id()),
                String.valueOf(f.tenantId()),
                f.fileName(),
                f.declaredContentType(),
                f.fileSize(),
                f.status().name(),
                f.scanStatus().name(),
                String.valueOf(f.ownerUserId()),
                f.version());
    }

    public record FileSummaryResponse(
            String fileId,
            String tenantId,
            String fileName,
            String declaredContentType,
            @NumericLong long fileSize,
            String status,
            String scanStatus,
            String ownerUserId,
            @NumericLong long version) {
    }
}
