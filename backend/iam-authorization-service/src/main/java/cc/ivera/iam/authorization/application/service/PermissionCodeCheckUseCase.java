package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionCodeRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.domain.model.AuthorizationDecision;
import cc.ivera.iam.authorization.domain.model.AuthorizationReason;
import cc.ivera.iam.authorization.domain.model.AuthorizationRequest;
import cc.ivera.iam.authorization.domain.model.AuthorizationResult;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Server-side PEP entry point (SPEC 1.5 / 6.3): resolves human readable
 * resource/operation codes to the numeric identifiers expected by the decision
 * engine. Any missing definition, missing permission version or dependency
 * failure yields an explicit DENY, never an implicit allow.
 */
public final class PermissionCodeCheckUseCase {

    private final PermissionCodeRepository permissionCodeRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationCheckUseCase authorizationCheckUseCase;
    private final AuthorizationDecisionRecordRepository decisionRecordRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public PermissionCodeCheckUseCase(
            PermissionCodeRepository permissionCodeRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationCheckUseCase authorizationCheckUseCase,
            AuthorizationDecisionRecordRepository decisionRecordRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.permissionCodeRepository = Objects.requireNonNull(permissionCodeRepository);
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.authorizationCheckUseCase = Objects.requireNonNull(authorizationCheckUseCase);
        this.decisionRecordRepository = Objects.requireNonNull(decisionRecordRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    public AuthorizationResult check(
            long tenantId,
            long subjectId,
            long sessionId,
            String resourceCode,
            String operationCode,
            String resourceInstanceId,
            String requestId,
            Map<String, Object> context) {
        Optional<Long> resourceId = permissionCodeRepository
                .findActiveResourceId(tenantId, resourceCode);
        Optional<Long> operationId = permissionCodeRepository
                .findActiveOperationId(tenantId, operationCode);
        if (resourceId.isEmpty() || operationId.isEmpty()) {
            return deny(tenantId, 0L);
        }
        long permissionVersion = permissionVersionRepository.getTenantPermissionVersion(tenantId);
        if (permissionVersion <= 0) {
            return deny(tenantId, 0L);
        }
        // DEF-125: Authoritatively inject resourceType & operation codes so named-code ABAC policies (incl. DENY) evaluate.
        Map<String, Object> enrichedContext = new java.util.LinkedHashMap<>();
        if (context != null) {
            enrichedContext.putAll(context);
        }
        enrichedContext.put("resourceType", resourceCode);
        enrichedContext.put("operation", operationCode);
        AuthorizationRequest request = new AuthorizationRequest(
                tenantId,
                subjectId,
                sessionId,
                resourceId.orElseThrow(),
                operationId.orElseThrow(),
                resourceInstanceId,
                permissionVersion,
                requestId,
                enrichedContext);
        return authorizationCheckUseCase.check(request);
    }

    private AuthorizationResult deny(long tenantId, long permissionVersion) {
        AuthorizationResult result = new AuthorizationResult(
                AuthorizationDecision.DENY,
                AuthorizationReason.NO_MATCHING_GRANT,
                idGenerator.nextId(),
                permissionVersion,
                java.util.List.of(),
                Map.of(),
                clock.instant());
        decisionRecordRepository.record(tenantId, result);
        return result;
    }
}
