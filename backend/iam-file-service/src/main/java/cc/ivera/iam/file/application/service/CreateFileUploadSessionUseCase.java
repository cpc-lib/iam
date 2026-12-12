package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CreateUploadSessionCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.model.FileObject;
import cc.ivera.iam.file.application.model.FileAggregate;
import cc.ivera.iam.file.application.model.UploadSession;
import cc.ivera.iam.file.application.model.UploadSessionResult;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.domain.model.FileObjectStatus;
import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;
import cc.ivera.iam.file.domain.model.UploadMode;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public class CreateFileUploadSessionUseCase {

    static final long PART_SIZE_BYTES = 5L * 1024 * 1024; // 5 MiB
    static final long MAX_FILE_SIZE = 53_687_091_200L; // 50 GiB
    static final String BUCKET_NAME = "iam-file-local";
    static final Duration MULTIPART_TTL = Duration.ofHours(1);
    private static final Set<String> BLOCKED_CONTENT_TYPES = Set.of(
            "text/html",
            "application/xhtml+xml",
            "application/javascript",
            "text/javascript",
            "image/svg+xml",
            "application/x-msdownload",
            "application/x-sh",
            "application/x-executable",
            "application/x-dosexec");

    private final FileUploadSessionRepository sessionRepository;
    private final FileObjectRepository fileObjectRepository;
    private final FileRepository fileRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final String bucketName;
    private final FileObjectStoragePort storagePort;
    private final TenantQuotaEnforcementPort quotaPort;

    public CreateFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator, clock, BUCKET_NAME, null, null);
    }

    public CreateFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String bucketName) {
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator, clock, bucketName, null, null);
    }

    public CreateFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String bucketName,
            FileObjectStoragePort storagePort) {
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator, clock, bucketName, storagePort, null);
    }

    public CreateFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String bucketName,
            FileObjectStoragePort storagePort,
            TenantQuotaEnforcementPort quotaPort) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.bucketName = (bucketName == null || bucketName.isBlank()) ? BUCKET_NAME : bucketName.trim();
        this.storagePort = storagePort;
        this.quotaPort = quotaPort;
    }

    @Transactional(rollbackFor = Exception.class)
    public UploadSessionResult execute(CreateUploadSessionCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant now = clock.instant();
        long sessionId = idGenerator.nextId();

        if (command.fileSize() > MAX_FILE_SIZE) {
            throw new ResourceNotFoundException("file size exceeds the 50 GiB policy ceiling");
        }
        validateUploadSecurity(command.fileName(), command.declaredContentType());

        boolean remoteStorage = storagePort != null && storagePort.supportsRemoteMultipart();
        boolean multipart = remoteStorage || command.fileSize() > PART_SIZE_BYTES;
        // Server-owned object key eliminates raw user filename path traversal (DEF-048).
        String objectKey = command.tenantId() + "/" + sessionId + extractSafeExtension(command.fileName());
        long quotaReservation = command.fileSize();

        if (multipart) {
            if (quotaPort != null) {
                quotaPort.reserveForUpload(command.tenantId(), quotaReservation);
            }
            long partSize = PART_SIZE_BYTES;
            int partCount = Math.max(1, (int) Math.ceil((double) command.fileSize() / partSize));
            String storageUploadId;
            if (remoteStorage) {
                storageUploadId = partCount > 1
                        ? storagePort.createMultipartUpload(bucketName, objectKey, command.declaredContentType())
                        : null;
            } else {
                storageUploadId = "upload-" + sessionId;
            }
            UploadSession session = new UploadSession(
                    sessionId,
                    command.tenantId(),
                    command.userId(),
                    command.fileName(),
                    command.fileSize(),
                    command.sha256Hex(),
                    command.declaredContentType(),
                    storageUploadId,
                    bucketName,
                    objectKey,
                    partSize,
                    partCount,
                    0,
                    UploadSessionStatus.INIT,
                    now.plus(MULTIPART_TTL),
                    null,
                    quotaReservation,
                    0,
                    List.of());
            sessionRepository.save(session);
            return new UploadSessionResult(
                    UploadMode.MULTIPART,
                    sessionId,
                    null,
                    UploadSessionStatus.INIT,
                    partSize,
                    partCount,
                    List.of(),
                    session.expireAt(),
                    0);
        }

        // INSTANT: object + file + completed session in one transaction (DEF-119).
        if (quotaPort != null) {
            quotaPort.commitInstant(command.tenantId(), quotaReservation);
        }
        long objectId = idGenerator.nextId();
        FileObject fileObject = new FileObject(
                objectId,
                command.sha256Hex(),
                command.fileSize(),
                bucketName,
                objectKey,
                null,
                "STANDARD",
                FileObjectStatus.ACTIVE,
                1L);
        FileObject storedObject = fileObjectRepository.saveOrReuse(fileObject);
        long resolvedObjectId = storedObject != null ? storedObject.id() : objectId;

        long fileId = idGenerator.nextId();
        FileAggregate file = new FileAggregate(
                fileId,
                command.tenantId(),
                resolvedObjectId,
                command.fileName(),
                command.declaredContentType(),
                command.fileSize(),
                command.sha256Hex(),
                command.userId(),
                FileState.VERIFYING,
                FileScanStatus.PENDING,
                false,
                0L,
                0L);
        fileRepository.save(file);

        UploadSession session = new UploadSession(
                sessionId,
                command.tenantId(),
                command.userId(),
                command.fileName(),
                command.fileSize(),
                command.sha256Hex(),
                command.declaredContentType(),
                null,
                bucketName,
                objectKey,
                PART_SIZE_BYTES,
                1,
                0,
                UploadSessionStatus.COMPLETED,
                now.plus(MULTIPART_TTL),
                fileId,
                quotaReservation,
                0,
                List.of());
        sessionRepository.save(session);

        return new UploadSessionResult(
                UploadMode.INSTANT,
                null,
                fileId,
                UploadSessionStatus.COMPLETED,
                null,
                null,
                List.of(),
                null,
                0);
    }

    private static void validateUploadSecurity(String fileName, String declaredContentType) {
        if (fileName == null || fileName.isBlank()
                || fileName.contains("..")
                || fileName.contains("/")
                || fileName.contains("\\")) {
            throw new IllegalArgumentException("fileName contains forbidden path traversal characters");
        }
        for (int i = 0; i < fileName.length(); i++) {
            if (fileName.charAt(i) < 0x20 || fileName.charAt(i) == 0x7f) {
                throw new IllegalArgumentException("fileName contains forbidden control characters");
            }
        }
        String normalizedMime = declaredContentType == null
                ? ""
                : declaredContentType.trim().toLowerCase(Locale.ROOT);
        int semi = normalizedMime.indexOf(';');
        if (semi > 0) {
            normalizedMime = normalizedMime.substring(0, semi).trim();
        }
        if (BLOCKED_CONTENT_TYPES.contains(normalizedMime)) {
            throw new IllegalArgumentException("declaredContentType is blocked by security policy: " + normalizedMime);
        }
    }

    private static String extractSafeExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) {
            return ".bin";
        }
        String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.matches("[a-z0-9]{1,12}") ? "." + ext : ".bin";
    }
}
