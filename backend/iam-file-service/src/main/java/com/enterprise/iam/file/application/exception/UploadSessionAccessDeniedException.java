package com.enterprise.iam.file.application.exception;

/**
 * Thrown when a caller attempts to read, sign, report, complete, or abort an upload session
 * owned by a different user within the same tenant (DEF-078).
 */
public final class UploadSessionAccessDeniedException extends FileResourceException {

    public UploadSessionAccessDeniedException(String message) {
        super("IAM_UPLOAD_SESSION_ACCESS_DENIED", message);
    }
}
