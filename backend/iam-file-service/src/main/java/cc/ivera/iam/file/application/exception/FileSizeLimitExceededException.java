package cc.ivera.iam.file.application.exception;

/**
 * OPT-FILE-02: Thrown when an upload exceeds the configured maximum file size policy ceiling (HTTP 413).
 */
public final class FileSizeLimitExceededException extends FileResourceException {

    public FileSizeLimitExceededException(String message) {
        super("IAM_FILE_SIZE_LIMIT_EXCEEDED", message);
    }
}
