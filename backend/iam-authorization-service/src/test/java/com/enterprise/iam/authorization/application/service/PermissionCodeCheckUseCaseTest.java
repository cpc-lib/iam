package com.enterprise.iam.authorization.application.service;

import com.enterprise.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import com.enterprise.iam.authorization.application.port.out.AuthorizationFactRepository;
import com.enterprise.iam.authorization.application.port.out.PermissionCodeRepository;
import com.enterprise.iam.authorization.application.port.out.PermissionVersionRepository;
import com.enterprise.iam.authorization.domain.model.AuthorizationDecision;
import com.enterprise.iam.authorization.domain.model.AuthorizationFacts;
import com.enterprise.iam.authorization.domain.model.AuthorizationReason;
import com.enterprise.iam.authorization.domain.model.AuthorizationResult;
import com.enterprise.iam.authorization.domain.model.GrantEffect;
import com.enterprise.iam.authorization.domain.model.ResolvedGrant;
import com.enterprise.iam.authorization.domain.service.DefaultAuthorizationEngine;
import com.enterprise.iam.authorization.infrastructure.persistence.InMemoryAuthorizationDecisionRecordRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionCodeCheckUseCaseTest {

    private static final long TENANT = 10001L;
    private static final long SUBJECT = 20001L;
    private static final long SESSION = 30001L;
    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    private final AtomicLong ids = new AtomicLong(1000);
    private final AuthorizationDecisionRecordRepository recordRepository =
            new InMemoryAuthorizationDecisionRecordRepository();

    @Test
    void resolvesCodesAndAllowsWhenGrantMatches() {
        PermissionCodeCheckUseCase useCase = useCase(
                new StaticCodeRepository(Optional.of(300L), Optional.of(400L)));
        AuthorizationFacts facts = new AuthorizationFacts(
                true, TENANT, 300L, 400L, 1L, true,
                List.of(new ResolvedGrant(9L, TENANT, SUBJECT, 300L, 400L,
                        GrantEffect.ALLOW, true, NOW.minusSeconds(60), null)));

        AuthorizationResult result = useCase.check(
                TENANT, SUBJECT, SESSION, "user", "create", null, "request-0001", Map.of());

        assertThat(result.decision()).isEqualTo(AuthorizationDecision.ALLOW);
        assertThat(result.reason()).isEqualTo(AuthorizationReason.GRANT_ALLOW);
    }

    @Test
    void unknownResourceCodeFailsClosed() {
        PermissionCodeCheckUseCase useCase = useCase(
                new StaticCodeRepository(Optional.empty(), Optional.of(400L)));

        AuthorizationResult result = useCase.check(
                TENANT, SUBJECT, SESSION, "unknown", "create", null, "request-0002", Map.of());

        assertThat(result.decision()).isEqualTo(AuthorizationDecision.DENY);
        assertThat(result.reasonCode()).isEqualTo("IAM_AUTHZ_NO_MATCHING_GRANT");
    }

    private PermissionCodeCheckUseCase useCase(PermissionCodeRepository codeRepository) {
        DefaultAuthorizationEngine engine = new DefaultAuthorizationEngine(
                Clock.fixed(NOW, ZoneOffset.UTC), ids::incrementAndGet);
        AuthorizationFactRepository factRepository = request -> new AuthorizationFacts(
                true, request.tenantId(), request.resourceId(), request.operationId(),
                1L, true, List.of(new ResolvedGrant(9L, request.tenantId(),
                request.subjectId(), request.resourceId(), request.operationId(),
                GrantEffect.ALLOW, true, NOW.minusSeconds(60), null)));
        AuthorizationCheckUseCase checkUseCase =
                new AuthorizationCheckUseCase(factRepository, engine, recordRepository);
        PermissionVersionRepository versionRepository = new PermissionVersionRepository() {
            @Override
            public long getTenantPermissionVersion(long tenantId) {
                return 1L;
            }

            @Override
            public long incrementTenantPermissionVersion(long tenantId, String reason) {
                return 2L;
            }
        };
        return new PermissionCodeCheckUseCase(
                codeRepository,
                versionRepository,
                checkUseCase,
                recordRepository,
                ids::incrementAndGet,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private record StaticCodeRepository(Optional<Long> resourceId, Optional<Long> operationId)
            implements PermissionCodeRepository {

        @Override
        public Optional<Long> findActiveResourceId(long tenantId, String resourceCode) {
            return resourceId;
        }

        @Override
        public Optional<Long> findActiveOperationId(long tenantId, String operationCode) {
            return operationId;
        }
    }
}
