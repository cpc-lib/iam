package cc.ivera.iam.file.application.model;

/**
 * A global {@code iam_file_object} row (fixed ds0) that no longer has any non-PURGED
 * {@code iam_file} reference across any tenant shard. Such rows are produced when the ds0
 * phase of a split write commits but the dsN phase fails (§10.9.8 red line 2), and must be
 * reclaimed so neither the object metadata nor the backing object-storage bytes leak.
 */
public record OrphanObject(long id, String bucketName, String objectKey, String status) {
}
