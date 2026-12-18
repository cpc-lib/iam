package cc.ivera.iam.file.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.file.application.command.FileAccessCommand;
import cc.ivera.iam.file.application.exception.FileLockedException;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.model.FileAccessResult;
import cc.ivera.iam.file.application.model.FileObject;
import cc.ivera.iam.file.application.model.FileReference;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileReferenceRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.domain.model.FileAccessMode;
import cc.ivera.iam.file.domain.model.FileReferenceStatus;
import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

public class AuthorizeFileDownloadUseCase {

    static final Duration DOWNLOAD_TTL = Duration.ofMinutes(5);
    static final String DOWNLOAD_BASE = "https://storage.local/download";

    private final FileRepository fileRepository;
    private final FileObjectRepository fileObjectRepository;
    private final FileReferenceRepository fileReferenceRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final ObjectUrlSignerPort urlSigner;
    private final AuditEventRecorder auditEventRecorder;

    public AuthorizeFileDownloadUseCase(
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(fileRepository, idGenerator, clock, DOWNLOAD_BASE);
    }

    public AuthorizeFileDownloadUseCase(
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String downloadBaseUrl) {
        this(fileRepository, null, null, idGenerator, clock, staticFallbackSigner(downloadBaseUrl));
    }

    public AuthorizeFileDownloadUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            ObjectUrlSignerPort urlSigner) {
        this(fileRepository, fileObjectRepository, null, idGenerator, clock, urlSigner);
    }

    public AuthorizeFileDownloadUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            FileReferenceRepository fileReferenceRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            ObjectUrlSignerPort urlSigner) {
        this(fileRepository, fileObjectRepository, fileReferenceRepository, idGenerator, clock, urlSigner, null);
    }

    public AuthorizeFileDownloadUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            FileReferenceRepository fileReferenceRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            ObjectUrlSignerPort urlSigner,
            AuditEventRecorder auditEventRecorder) {
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.fileObjectRepository = fileObjectRepository;
        this.fileReferenceRepository = fileReferenceRepository;
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.urlSigner = Objects.requireNonNull(urlSigner, "urlSigner must not be null");
        this.auditEventRecorder = auditEventRecorder;
    }

    public FileAccessResult execute(FileAccessCommand command) {
        return execute(command, null);
    }

    public FileAccessResult execute(FileAccessCommand command, Long callerUserId) {
        Objects.requireNonNull(command, "command must not be null");
        return authorize(command, DOWNLOAD_TTL, FileAccessMode.PROXY, callerUserId);
    }

    protected FileAccessResult authorize(FileAccessCommand command, Duration ttl, FileAccessMode defaultMode) {
        return authorize(command, ttl, defaultMode, null);
    }

    protected FileAccessResult authorize(
            FileAccessCommand command, Duration ttl, FileAccessMode defaultMode, Long callerUserId) {
        var file = fileRepository.findById(command.tenantId(), command.fileId())
                .orElseThrow(() -> new ResourceNotFoundException("file not found"));
        // OPT-FILE-04 / DEF-200: Object-level owner check (Fail-Closed horizontal IDOR prevention,
        // enforced regardless of whether referenceId is provided until an explicit Share ACL port grants access).
        if (callerUserId != null && callerUserId > 0
                && file.ownerUserId() > 0 && callerUserId != file.ownerUserId()) {
            throw new UploadSessionAccessDeniedException("file belongs to another user");
        }
        if (file.status() != FileState.AVAILABLE
                || file.scanStatus() != FileScanStatus.CLEAN) {
            throw new FileLockedException("file is not available for access in status "
                    + file.status() + "/" + file.scanStatus());
        }
        // Reference-level authorization check (DEF-055): when referenceId is supplied,
        // verify it is active and bound to the exact file, resourceId, and resourceInstanceKey.
        if (fileReferenceRepository != null && command.referenceId() != null) {
            FileReference ref = fileReferenceRepository.findById(command.tenantId(), command.referenceId())
                    .orElseThrow(() -> new ResourceNotFoundException("file reference not found"));
            if (ref.status() != FileReferenceStatus.ACTIVE
                    || ref.fileId() != command.fileId()
                    || ref.resourceId() != command.resourceId()
                    || !ref.resourceInstanceKey().equals(command.resourceInstanceKey())) {
                throw new FileLockedException("file reference does not authorize access to this resource instance");
            }
        }

        FileAccessMode mode = resolveMode(command, defaultMode);
        Instant expiresAt = clock.instant().plus(ttl);
        long auditId = idGenerator.nextId();
        FileObject object = fileObjectRepository == null
                ? null
                : fileObjectRepository.findById(file.objectId()).orElse(null);
        String bucketName = object != null ? object.bucketName() : CreateFileUploadSessionUseCase.BUCKET_NAME;
        String objectKey = object != null
                ? object.objectKey()
                : command.tenantId() + "/" + file.objectId() + "/" + file.fileName();
        String accessUrl = urlSigner.signObjectDownloadUrl(
                bucketName, objectKey, command.fileId(), auditId, mode, ttl,
                file.fileName(), file.declaredContentType());
        if (auditEventRecorder != null) {
            long effectiveActorId = (callerUserId != null && callerUserId > 0)
                    ? callerUserId
                    : (file.ownerUserId() > 0 ? file.ownerUserId() : 1L);
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    effectiveActorId,
                    mode == FileAccessMode.SANDBOX_PREVIEW ? "FILE_PREVIEW" : "FILE_DOWNLOAD",
                    "FILE",
                    command.fileId(),
                    java.util.Map.of("auditId", String.valueOf(auditId), "mode", mode.name(), "fileName", file.fileName()),
                    command.traceId(),
                    clock.instant()));
        }
        return new FileAccessResult(mode, accessUrl, expiresAt, auditId);
    }

    private FileAccessMode resolveMode(FileAccessCommand command, FileAccessMode defaultMode) {
        if (command.requestedMode() == null
                || command.requestedMode() == FileAccessMode.AUTO) {
            return defaultMode;
        }
        return command.requestedMode();
    }

    private static ObjectUrlSignerPort staticFallbackSigner(String downloadBaseUrl) {
        String normalizedBase = (downloadBaseUrl == null || downloadBaseUrl.isBlank())
                ? DOWNLOAD_BASE
                : downloadBaseUrl.trim().replaceAll("/+$", "");
        return new ObjectUrlSignerPort() {
            @Override
            public String signPartUploadUrl(
                    String bucketName, String objectKey, long uploadId, int partNumber, Duration ttl) {
                throw new UnsupportedOperationException("upload signing not configured");
            }

            @Override
            public String signObjectDownloadUrl(
                    String bucketName, String objectKey, long fileId, long auditId, FileAccessMode mode, Duration ttl) {
                return normalizedBase + "/" + fileId + "?audit=" + auditId + "&mode=" + mode.name();
            }
        };
    }
}
