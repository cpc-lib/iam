package cc.ivera.iam.identity.application.port.out;

/**
 * Outbound port used by {@link cc.ivera.iam.identity.application.service.GetPageSchemaUseCase}
 * to filter page operations (buttons) strictly against the caller's effective RBAC/ABAC permissions.
 * Implementations MUST be Fail-Closed (any denial or PDP unavailability returns {@code false}).
 */
public interface PageOperationAuthorizationPort {

    boolean isAllowed(long tenantId, long subjectId, long sessionId, String resourceCode, String operationCode);
}
