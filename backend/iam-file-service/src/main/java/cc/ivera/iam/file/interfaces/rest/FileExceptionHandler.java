package cc.ivera.iam.file.interfaces.rest;

import cc.ivera.iam.common.web.ApiErrorResponses;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.file.application.exception.DomainInvariantException;
import cc.ivera.iam.file.application.exception.FileLockedException;
import cc.ivera.iam.file.application.exception.FileContentProofException;
import cc.ivera.iam.file.application.exception.FileResourceException;
import cc.ivera.iam.file.application.exception.FileSizeLimitExceededException;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FileExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleNotFound(ResourceNotFoundException ex) {
        return ApiErrorResponses.error(HttpStatus.NOT_FOUND, ex.code());
    }

    @ExceptionHandler(VersionConflictException.class)
    public ResponseEntity<ApiResponse<Object>> handleConflict(VersionConflictException ex) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, ex.code());
    }

    @ExceptionHandler(DomainInvariantException.class)
    public ResponseEntity<ApiResponse<Object>> handleInvariant(DomainInvariantException ex) {
        return ApiErrorResponses.error(HttpStatus.UNPROCESSABLE_ENTITY, ex.code());
    }

    @ExceptionHandler(UploadSessionAccessDeniedException.class)
    public ResponseEntity<ApiResponse<Object>> handleUploadSessionAccessDenied(UploadSessionAccessDeniedException ex) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, ex.code());
    }

    @ExceptionHandler(FileContentProofException.class)
    public ResponseEntity<ApiResponse<Object>> handleContentProof(FileContentProofException ex) {
        return ApiErrorResponses.error(HttpStatus.UNPROCESSABLE_ENTITY, ex.code());
    }

    @ExceptionHandler(FileLockedException.class)
    public ResponseEntity<ApiResponse<Object>> handleLocked(FileLockedException ex) {
        return ApiErrorResponses.error(HttpStatus.LOCKED, ex.code());
    }

    @ExceptionHandler(FileSizeLimitExceededException.class)
    public ResponseEntity<ApiResponse<Object>> handleSizeLimitExceeded(FileSizeLimitExceededException ex) {
        return ApiErrorResponses.error(HttpStatus.PAYLOAD_TOO_LARGE, ex.code());
    }

    @ExceptionHandler(FileResourceException.class)
    public ResponseEntity<ApiResponse<Object>> handleGeneric(FileResourceException ex) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, ex.code());
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, ex.errorCode());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Object>> handleIllegalArgument(IllegalArgumentException ex) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST");
    }
}
