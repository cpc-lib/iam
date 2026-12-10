package com.enterprise.iam.file.application.service;

import com.enterprise.iam.file.application.command.AbortUploadCommand;
import com.enterprise.iam.file.application.exception.ResourceNotFoundException;
import com.enterprise.iam.file.application.exception.UploadSessionAccessDeniedException;
import com.enterprise.iam.file.application.exception.VersionConflictException;
import com.enterprise.iam.file.application.port.out.FileObjectStoragePort;
import com.enterprise.iam.file.application.port.out.FileUploadSessionRepository;

import java.util.Objects;

public final class AbortFileUploadSessionUseCase {

    private final FileUploadSessionRepository sessionRepository;
    private final FileObjectStoragePort storagePort;

    public AbortFileUploadSessionUseCase(FileUploadSessionRepository sessionRepository) {
        this(sessionRepository, null);
    }

    public AbortFileUploadSessionUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectStoragePort storagePort) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.storagePort = storagePort;
    }

    public void execute(AbortUploadCommand command) {
        execute(command, null);
    }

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
    }
}
