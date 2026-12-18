package cc.ivera.iam.file.infrastructure.persistence.row;

import java.time.Instant;

public record UploadSessionRow(
        long id,
        long tenantId,
        long userId,
        String fileName,
        long fileSize,
        String wholeSha256Hex,
        String declaredContentType,
        String storageUploadId,
        String bucketName,
        String objectKey,
        long partSize,
        int partCount,
        int uploadedPartCount,
        String status,
        Instant expireAt,
        Long completedFileId,
        long quotaReservationBytes,
        long version) {
}
