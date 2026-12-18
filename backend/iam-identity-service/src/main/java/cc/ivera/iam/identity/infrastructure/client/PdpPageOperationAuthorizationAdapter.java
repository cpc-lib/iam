package cc.ivera.iam.identity.infrastructure.client;

import cc.ivera.iam.identity.application.port.out.PageOperationAuthorizationPort;
import cc.ivera.iam.security.permission.PermissionCheckCommand;
import cc.ivera.iam.security.permission.PermissionDecisionClient;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * PDP-backed Fail-Closed adapter for filtering page UI operation buttons.
 * Returns {@code true} ONLY when the authorization service explicitly returns {@code ALLOW}.
 */
public class PdpPageOperationAuthorizationAdapter implements PageOperationAuthorizationPort {

    private final PermissionDecisionClient decisionClient;

    public PdpPageOperationAuthorizationAdapter(PermissionDecisionClient decisionClient) {
        this.decisionClient = Objects.requireNonNull(decisionClient, "decisionClient must not be null");
    }

    @Override
    public boolean isAllowed(
            long tenantId,
            long subjectId,
            long sessionId,
            String resourceCode,
            String operationCode) {
        if (tenantId <= 0 || subjectId <= 0
                || resourceCode == null || resourceCode.isBlank()
                || operationCode == null || operationCode.isBlank()) {
            return false;
        }
        try {
            PermissionDecisionClient.Decision decision = decisionClient.decide(new PermissionCheckCommand(
                    tenantId,
                    subjectId,
                    Math.max(0L, sessionId),
                    resourceCode,
                    operationCode,
                    null,
                    UUID.randomUUID().toString(),
                    Map.of()));
            return decision == PermissionDecisionClient.Decision.ALLOW;
        } catch (RuntimeException ex) {
            // Fail-Closed: hide button whenever PDP is unavailable or errors
            return false;
        }
    }
}
