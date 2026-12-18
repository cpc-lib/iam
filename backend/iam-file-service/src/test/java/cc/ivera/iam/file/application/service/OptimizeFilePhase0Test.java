package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CreateUploadSessionCommand;
import cc.ivera.iam.file.application.command.DeleteFileCommand;
import cc.ivera.iam.file.application.command.FileAccessCommand;
import cc.ivera.iam.file.application.exception.FileSizeLimitExceededException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.model.ExpiredSession;
import cc.ivera.iam.file.application.model.FileAggregate;
import cc.ivera.iam.file.application.model.UploadSession;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.file.application.port.out.UploadSessionReaperRepository;
import cc.ivera.iam.file.domain.model.FileAccessMode;
import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;
import cc.ivera.iam.file.infrastructure.storage.S3PresignerUrlAdapter;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression tests for OPTIMIZE.md file management P0/P1 fixes:
 * OPT-FILE-01, OPT-FILE-02, OPT-FILE-03, OPT-FILE-04.
 */
class OptimizeFilePhase0Test {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-16T15:00:00Z"), ZoneOffset.UTC);

    @Test
    void adaptivePartSizeStaysUnder1000PartsEvenAt50GiBAndExceedingThrows413() {
        long fiftyGiB = 53_687_091_200L;
        long partSize = CreateFileUploadSessionUseCase.calculateAdaptivePartSize(fiftyGiB);
        int partCount = (int) Math.ceil((double) fiftyGiB / partSize);
        assertEquals(64L * 1024 * 1024, partSize);
        assertTrue(partCount <= 1000 && partCount < 10_000);

        assertThrows(FileSizeLimitExceededException.class, () -> new CreateUploadSessionCommand(
                10002L, 2001L, "huge.bin", fiftyGiB + 1L,
                "a".repeat(64), "application/octet-stream",
                1L, "doc-1", null, "trace-1"));
    }

    @Test
    void reaperAbortsExpiredRemoteMultipartUploadsToPreventBillingLeaks() {
        UploadSessionReaperRepository reaperRepo = mock(UploadSessionReaperRepository.class);
        FileUploadSessionRepository sessionRepo = mock(FileUploadSessionRepository.class);
        FileObjectStoragePort storagePort = mock(FileObjectStoragePort.class);

        ExpiredSession expired = new ExpiredSession(10002L, 5001L, 1024L, 0L);
        when(reaperRepo.findExpiredActiveSessions(fixedClock.instant(), 10)).thenReturn(List.of(expired));
        when(reaperRepo.expireAndRelease(expired)).thenReturn(true);
        when(storagePort.supportsRemoteMultipart()).thenReturn(true);
        UploadSession session = new UploadSession(
                5001L, 10002L, 2001L, "big.zip", 1024L, "b".repeat(64), "application/zip",
                "s3-mp-123", "iam-bucket", "10002/5001.zip", 5L * 1024 * 1024, 2, 1,
                UploadSessionStatus.EXPIRED, fixedClock.instant().minusSeconds(60),
                null, 1024L, 1L, List.of(1));
        when(sessionRepo.findById(10002L, 5001L)).thenReturn(Optional.of(session));

        UploadSessionReaperUseCase reaper = new UploadSessionReaperUseCase(
                reaperRepo, fixedClock, sessionRepo, storagePort);
        assertEquals(1, reaper.reapOnce(10));
        verify(storagePort).abortMultipartUpload("iam-bucket", "10002/5001.zip", "s3-mp-123");
    }

    @Test
    void downloadAndDeleteBlockCrossUserHorizontalIdorWhenNotOwner() {
        FileRepository fileRepo = mock(FileRepository.class);
        FileAggregate otherUsersFile = new FileAggregate(
                7001L, 10002L, 8001L, "薪资单.pdf", "application/pdf", 1024L, "c".repeat(64),
                2001L, FileState.AVAILABLE, FileScanStatus.CLEAN, false, 0L, 1L);
        when(fileRepo.findById(10002L, 7001L)).thenReturn(Optional.of(otherUsersFile));

        AuthorizeFileDownloadUseCase downloadUseCase = new AuthorizeFileDownloadUseCase(
                fileRepo, () -> 9001L, fixedClock);
        FileAccessCommand cmd = new FileAccessCommand(
                10002L, 7001L, 1L, "doc-1", null, FileAccessMode.AUTO, false, "trace-idor");

        // Another user (2002) cannot download user 2001's private file without a reference grant
        assertThrows(UploadSessionAccessDeniedException.class, () -> downloadUseCase.execute(cmd, 2002L));
        // Owner (2001) succeeds
        assertEquals(9001L, downloadUseCase.execute(cmd, 2001L).auditId());

        DeleteLogicalFileUseCase deleteUseCase = new DeleteLogicalFileUseCase(
                fileRepo, mock(FileObjectRepository.class), () -> 9002L);
        DeleteFileCommand delCmd = new DeleteFileCommand(10002L, 7001L, 1L, "cleanup", "trace-del");
        assertThrows(UploadSessionAccessDeniedException.class, () -> deleteUseCase.execute(delCmd, 2002L));
    }

    @Test
    void s3PresignerEncodesRfc5987FilenamesAndBlocksHtmlSvgInlinePreview() {
        String disp = S3PresignerUrlAdapter.buildContentDisposition("attachment", "2026年Q4合同.pdf");
        assertTrue(disp.startsWith("attachment; filename=\""));
        assertTrue(disp.contains("filename*=UTF-8''2026%E5%B9%B4Q4%E5%90%88%E5%90%8C.pdf"));

        assertEquals("application/pdf", S3PresignerUrlAdapter.resolveSafePreviewMime("application/pdf; charset=utf-8"));
        assertEquals("image/png", S3PresignerUrlAdapter.resolveSafePreviewMime("image/png"));
        assertNull(S3PresignerUrlAdapter.resolveSafePreviewMime("text/html"));
        assertNull(S3PresignerUrlAdapter.resolveSafePreviewMime("image/svg+xml"));
        assertNull(S3PresignerUrlAdapter.resolveSafePreviewMime("application/javascript"));
    }
}
