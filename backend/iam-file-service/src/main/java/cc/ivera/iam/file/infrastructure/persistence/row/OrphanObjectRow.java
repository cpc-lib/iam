package cc.ivera.iam.file.infrastructure.persistence.row;

public record OrphanObjectRow(
        long id,
        String bucketName,
        String objectKey,
        String status) {
}
