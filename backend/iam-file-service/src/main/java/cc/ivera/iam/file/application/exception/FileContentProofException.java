package cc.ivera.iam.file.application.exception;

public class FileContentProofException extends FileResourceException {

    public FileContentProofException(String message) {
        super("IAM_FILE_CONTENT_PROOF_FAILED", message);
    }

    public FileContentProofException(String message, Throwable cause) {
        super("IAM_FILE_CONTENT_PROOF_FAILED", message, cause);
    }
}
