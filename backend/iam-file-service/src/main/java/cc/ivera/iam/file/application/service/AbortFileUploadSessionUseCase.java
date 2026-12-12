package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.AbortUploadCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class AbortFileUploadSessionUseCase {

    private final FileUploadSessionRepository sessionRepository;
    private final FileObjectStoragePort storagePort;
    private final TenantQuotaEnforcementPort quotaPort;

    public AbortFileUploadSessionUseCase(FileUploadSessionRepository sessionRepository) {
        this(sessionRepository, null, null);
    }

    public AbortFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectStoragePort storagePort) {
        this(sessionRepository, storagePort, null);
    }

    public AbortFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectStoragePort storagePort,
            TenantQuotaEnforcementPort quotaPort) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.storagePort = storagePort;
        this.quotaPort = quotaPort;
    }

    @Transactional(rollbackFor = Exception.class)
    public void execute(AbortUploadCommand command) {
        execute(command, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void execute(AbortUploadCommand command, Long callerUserId) {
        Objects.requireNonNull(command, "command must not be null");
        var session = sessionRepository.findById(command.tenantId(), command.uploadId())
                .orElseThrow(() -> new ResourceNotFoundException("upload session not found"));
        if (callerUserId != null && callerUserId != session.userId()) {
            throw new UploadSessionAccessDeniedException("upload session belongs to another user");
        }
        if (session.version() != command.version()) {
            throw new VersionConflictException("session version mismatch");
        }
        UploadSessionStatus status = session.status();
        if (status == UploadSessionStatus.COMPLETED
                || status == UploadSessionStatus.ABORTED
                || status == UploadSessionStatus.EXPIRED
                || status == UploadSessionStatus.FAILED) {
            throw new VersionConflictException("session is already terminal in status " + status);
        }
        if (storagePort != null
                && storagePort.supportsRemoteMultipart()
                && session.storageUploadId() != null
                && !session.storageUploadId().isBlank()
                && !session.storageUploadId().startsWith("upload-")) {
            storagePort.abortMultipartUpload(
                    session.bucketName(),
                    session.objectKey(),
                    session.storageUploadId());
        }
        sessionRepository.abort(command.tenantId(), command.uploadId(), command.version());
        if (quotaPort != null) {
            quotaPort.releaseReservation(session.tenantId(), session.quotaReservationBytes());
        }
    }
}
