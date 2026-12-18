package cc.ivera.iam.identity.interfaces.http.dto;

/**
 * Optional request body for {@code POST /admin/v1/users/{userId}/assignments/{assignmentId}/set-primary}.
 */
public record SetPrimaryAssignmentRequest(Boolean revokePreviousPrimary) {
}
