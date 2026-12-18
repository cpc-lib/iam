package cc.ivera.iam.identity.domain.model;

import java.util.Objects;

/**
 * Typed domain exception carrying standardized SPEC §2.2 / §5.4 error codes and HTTP status codes
 * without coupling the domain/application layers to Spring Web types.
 */
public class UserAssignmentException extends RuntimeException {

    public static final String CODE_INVALID_REQUEST = "IAM_INVALID_REQUEST";
    public static final String CODE_PRIMARY_REQUIRED = "IAM_PRIMARY_ASSIGNMENT_REQUIRED";
    public static final String CODE_ASSIGNMENT_CONFLICT = "IAM_ASSIGNMENT_CONFLICT";
    public static final String CODE_PRIMARY_CONFLICT = "IAM_PRIMARY_ASSIGNMENT_CONFLICT";
    public static final String CODE_TARGET_INVALID = "IAM_ASSIGNMENT_TARGET_INVALID";
    public static final String CODE_APPROVAL_DEPT_NOT_ASSIGNED = "IAM_APPROVAL_DEPARTMENT_NOT_ASSIGNED";
    public static final String CODE_ORG_SERVICE_UNAVAILABLE = "IAM_ORGANIZATION_SERVICE_UNAVAILABLE";
    public static final String CODE_USER_NOT_FOUND = "IAM_USER_NOT_FOUND";
    public static final String CODE_ASSIGNMENT_NOT_FOUND = "IAM_ASSIGNMENT_NOT_FOUND";

    private final int httpStatus;
    private final String errorCode;

    public UserAssignmentException(int httpStatus, String errorCode, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
    }

    public UserAssignmentException(int httpStatus, String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String errorCode() {
        return errorCode;
    }

    public static UserAssignmentException badRequest(String errorCode, String message) {
        return new UserAssignmentException(400, errorCode, message);
    }

    public static UserAssignmentException forbidden(String errorCode, String message) {
        return new UserAssignmentException(403, errorCode, message);
    }

    public static UserAssignmentException notFound(String errorCode, String message) {
        return new UserAssignmentException(404, errorCode, message);
    }

    public static UserAssignmentException conflict(String errorCode, String message) {
        return new UserAssignmentException(409, errorCode, message);
    }

    public static UserAssignmentException unprocessable(String errorCode, String message) {
        return new UserAssignmentException(422, errorCode, message);
    }

    public static UserAssignmentException serviceUnavailable(String errorCode, String message, Throwable cause) {
        return new UserAssignmentException(503, errorCode, message, cause);
    }
}
