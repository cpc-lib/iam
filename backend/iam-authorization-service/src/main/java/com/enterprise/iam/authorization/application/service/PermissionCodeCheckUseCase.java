package com.enterprise.iam.authorization.application.service;

import com.enterprise.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import com.enterprise.iam.authorization.application.port.out.PermissionCodeRepository;
import com.enterprise.iam.authorization.application.port.out.PermissionVersionRepository;
import com.enterprise.iam.authorization.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.authorization.domain.model.AuthorizationDecision;
import com.enterprise.iam.authorization.domain.model.AuthorizationReason;
import com.enterprise.iam.authorization.domain.model.AuthorizationRequest;
import com.enterprise.iam.authorization.domain.model.AuthorizationResult;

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
        AuthorizationRequest request = new AuthorizationRequest(
                tenantId,
                subjectId,
                sessionId,
                resourceId.orElseThrow(),
                operationId.orElseThrow(),
                resourceInstanceId,
                permissionVersion,
                requestId,
                context);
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
