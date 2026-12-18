package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CreateUploadSessionCommand;
import cc.ivera.iam.file.application.exception.FileSizeLimitExceededException;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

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
    private final TransactionTemplate transaction;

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
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator, clock, bucketName,
                storagePort, quotaPort, null);
    }

    public CreateFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String bucketName,
            FileObjectStoragePort storagePort,
            TenantQuotaEnforcementPort quotaPort,
            TransactionTemplate transaction) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.bucketName = (bucketName == null || bucketName.isBlank()) ? BUCKET_NAME : bucketName.trim();
        this.storagePort = storagePort;
        this.quotaPort = quotaPort;
        this.transaction = transaction;
    }

    public UploadSessionResult execute(CreateUploadSessionCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant now = clock.instant();
        long sessionId = idGenerator.nextId();

        if (command.fileSize() > MAX_FILE_SIZE) {
            throw new FileSizeLimitExceededException("file size exceeds the 50 GiB policy ceiling");
        }
        validateUploadSecurity(command.fileName(), command.declaredContentType());

        FileObject reusableObject = fileRepository.findReusableObjectIdForOwner(
                        command.tenantId(), command.userId(), command.sha256Hex(), command.fileSize())
                .flatMap(fileObjectRepository::findById)
                .filter(object -> object.status() == FileObjectStatus.ACTIVE)
                .orElse(null);
        boolean remoteStorage = storagePort != null && storagePort.supportsRemoteMultipart();
        // A hash identifies content but never proves ownership (DEF-150). Without an existing
        // AVAILABLE/CLEAN file owned by this exact tenant+uploader, require real byte upload.
        boolean multipart = reusableObject == null;
        // Server-owned object key eliminates raw user filename path traversal (DEF-048).
        String objectKey = command.tenantId() + "/" + sessionId + extractSafeExtension(command.fileName());
        long quotaReservation = command.fileSize();

        if (multipart) {
            // MULTIPART touches only tenant-sharded tables (dsN): one single-shard transaction.
            return inTransaction(() -> {
                if (quotaPort != null) {
                    quotaPort.reserveForUpload(command.tenantId(), quotaReservation);
                }
                long partSize = calculateAdaptivePartSize(command.fileSize());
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
            });
        }

        // INSTANT (DEF-119/DEF-150): ownership was established by the tenant+owner-scoped
        // AVAILABLE/CLEAN file query above. Only increment that exact ACTIVE object on ds0;
        // never resolve a global hash from an uploader who has not proved content ownership.
        // ds0 and dsN remain independent single-shard transactions (§10.9.3 / §10.9.8).
        inTransactionWithoutResult(() -> fileObjectRepository.incrementReferenceCount(reusableObject.id()));
        long resolvedObjectId = reusableObject.id();

        long fileId = idGenerator.nextId();
        return inTransaction(() -> {
            if (quotaPort != null) {
                quotaPort.commitInstant(command.tenantId(), quotaReservation);
            }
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
                    reusableObject.bucketName(),
                    reusableObject.objectKey(),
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
        });
    }

    private <T> T inTransaction(Supplier<T> action) {
        if (transaction == null) {
            return action.get();
        }
        return transaction.execute(status -> action.get());
    }

    private void inTransactionWithoutResult(Runnable action) {
        if (transaction == null) {
            action.run();
            return;
        }
        transaction.executeWithoutResult(status -> action.run());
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

    /**
     * OPT-FILE-02: Dynamic adaptive part size guaranteeing partCount <= 800 even at the 50 GiB ceiling
     * (never breaching S3/DB 10,000-part limit).
     */
    static long calculateAdaptivePartSize(long fileSizeBytes) {
        if (fileSizeBytes <= 100L * 1024 * 1024) {
            return 5L * 1024 * 1024;
        }
        if (fileSizeBytes <= 1024L * 1024 * 1024) {
            return 16L * 1024 * 1024;
        }
        if (fileSizeBytes <= 10L * 1024 * 1024 * 1024) {
            return 32L * 1024 * 1024;
        }
        return 64L * 1024 * 1024;
    }
}
