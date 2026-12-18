package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.model.ExpiredSession;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.file.application.port.out.UploadSessionReaperRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/**
 * Expires active upload sessions (INIT/UPLOADING/VERIFYING/MERGING) whose expire_at has
 * passed, releases their quota reservation, and aborts any remote multipart upload on S3/RustFS
 * to prevent cloud storage billing leaks (OPT-FILE-03).
 */
public final class UploadSessionReaperUseCase {

    private static final Logger log = LoggerFactory.getLogger(UploadSessionReaperUseCase.class);

    private final UploadSessionReaperRepository repository;
    private final Clock clock;
    private final FileUploadSessionRepository sessionRepository;
    private final FileObjectStoragePort storagePort;

    public UploadSessionReaperUseCase(UploadSessionReaperRepository repository, Clock clock) {
        this(repository, clock, null, null);
    }

    public UploadSessionReaperUseCase(
            UploadSessionReaperRepository repository,
            Clock clock,
            FileUploadSessionRepository sessionRepository,
            FileObjectStoragePort storagePort) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.sessionRepository = sessionRepository;
        this.storagePort = storagePort;
    }

    public int reapOnce(int limit) {
        List<ExpiredSession> expired = repository.findExpiredActiveSessions(clock.instant(), limit);
        int reaped = 0;
        for (ExpiredSession session : expired) {
            try {
                if (repository.expireAndRelease(session)) {
                    abortRemoteMultipartBestEffort(session);
                    reaped++;
                }
            } catch (RuntimeException ex) {
                log.error("failed to expire upload session {}", session.sessionId(), ex);
            }
        }
        return reaped;
    }

    private void abortRemoteMultipartBestEffort(ExpiredSession expired) {
        if (sessionRepository == null || storagePort == null || !storagePort.supportsRemoteMultipart()) {
            return;
        }
        sessionRepository.findById(expired.tenantId(), expired.sessionId()).ifPresent(session -> {
            String uploadId = session.storageUploadId();
            if (uploadId != null && !uploadId.isBlank() && !uploadId.startsWith("upload-")) {
                try {
                    storagePort.abortMultipartUpload(session.bucketName(), session.objectKey(), uploadId);
                } catch (RuntimeException ex) {
                    log.warn("failed to abort expired remote multipart upload sessionId={}, key={}",
                            expired.sessionId(), session.objectKey(), ex);
                }
            }
        });
    }
}
