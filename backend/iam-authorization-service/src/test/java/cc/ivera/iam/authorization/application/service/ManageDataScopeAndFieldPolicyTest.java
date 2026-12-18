package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ManageDataScopeAndFieldPolicyTest {

    @Test
    void dataScopeUpdateAndDeleteBumpPermissionVersionEvictCacheAndAudit() {
        AtomicBoolean active = new AtomicBoolean(true);
        AtomicLong versionCounter = new AtomicLong(10L);
        List<AuditEvent> events = new ArrayList<>();
        AuthorizationPlanCache planCache = mock(AuthorizationPlanCache.class);

        DataScopeRepository repo = new DataScopeRepository() {
            @Override
            public long create(long tenantId, String scopeCode, String scopeName, String scopeType, Long customPolicyId) {
                return 1001L;
            }

            @Override
            public boolean update(long tenantId, long id, String scopeName, String scopeType, Long customPolicyId) {
                return tenantId == 1L && id == 1001L && active.get();
            }

            @Override
            public boolean softDelete(long tenantId, long id) {
                return tenantId == 1L && id == 1001L && active.compareAndSet(true, false);
            }
        };
        PermissionVersionRepository versionRepo = new PermissionVersionRepository() {
            @Override
            public long getTenantPermissionVersion(long tenantId) {
                return versionCounter.get();
            }

            @Override
            public long incrementTenantPermissionVersion(long tenantId, String reason) {
                return versionCounter.incrementAndGet();
            }
        };
        AuditEventRecorder recorder = events::add;

        ManageDataScopeUseCase useCase = new ManageDataScopeUseCase(repo, versionRepo, planCache, recorder);

        var updated = useCase.update(1L, 1001L, "Team Docs", "TEAM_AND_CHILDREN", null, 42L);
        assertEquals(1001L, updated.id());
        assertEquals(11L, updated.permissionVersion());
        assertEquals("ACTIVE", updated.status());
        assertEquals("DATA_SCOPE_UPDATED", events.get(0).action());

        var deleted = useCase.delete(1L, 1001L, 42L);
        assertEquals(12L, deleted.permissionVersion());
        assertEquals("DISABLED", deleted.status());
        assertEquals("DATA_SCOPE_DELETED", events.get(1).action());

        assertThrows(NoSuchElementException.class, () -> useCase.delete(1L, 1001L, 42L));
        verify(planCache, org.mockito.Mockito.times(2)).evictTenant(1L);
    }

    @Test
    void fieldPolicyUpdateEnforcesHiddenInvariantAndSupportsDelete() {
        AtomicBoolean active = new AtomicBoolean(true);
        List<AuditEvent> events = new ArrayList<>();
        AuthorizationPlanCache planCache = mock(AuthorizationPlanCache.class);

        FieldPolicyRepository repo = new FieldPolicyRepository() {
            @Override
            public long create(long tenantId, long resourceId, long operationId, long fieldId,
                               boolean readable, boolean writable, boolean hidden,
                               Long maskStrategyId, int priority) {
                return 2001L;
            }

            @Override
            public boolean update(long tenantId, long id, boolean readable, boolean writable, boolean hidden,
                                  Long maskStrategyId, int priority) {
                return tenantId == 1L && id == 2001L && active.get();
            }

            @Override
            public boolean softDelete(long tenantId, long id) {
                return tenantId == 1L && id == 2001L && active.compareAndSet(true, false);
            }
        };
        PermissionVersionRepository versionRepo = new PermissionVersionRepository() {
            @Override
            public long getTenantPermissionVersion(long tenantId) {
                return 20L;
            }

            @Override
            public long incrementTenantPermissionVersion(long tenantId, String reason) {
                return 20L;
            }
        };
        AuditEventRecorder recorder = events::add;

        ManageFieldPolicyUseCase useCase = new ManageFieldPolicyUseCase(repo, versionRepo, planCache, recorder);

        assertThrows(DomainInvariantException.class,
                () -> useCase.update(1L, 2001L, true, false, true, null, 1, 99L));

        var updated = useCase.update(1L, 2001L, true, false, false, 3001L, 5, 99L);
        assertEquals(20L, updated.permissionVersion());
        assertEquals("ACTIVE", updated.status());
        assertEquals("FIELD_POLICY_UPDATED", events.get(0).action());

        var deleted = useCase.delete(1L, 2001L, 99L);
        assertEquals("DISABLED", deleted.status());
        assertTrue(events.stream().anyMatch(e -> "FIELD_POLICY_DELETED".equals(e.action())));
        assertThrows(NoSuchElementException.class, () -> useCase.update(1L, 2001L, true, false, false, null, 0, 99L));
    }
}
