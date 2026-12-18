package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AbacPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.domain.model.AbacPolicy;
import cc.ivera.iam.authorization.domain.model.GrantEffect;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AbacPolicyUseCase} covering the unified audit
 * recording contract (spec §14.2.7): CREATE/UPDATE/DELETE ABAC_POLICY audit
 * facts are appended within the write transaction whenever an operator is
 * present, and never fabricated for operator-less system paths.
 */
class AbacPolicyUseCaseTest {

    private static final long TENANT_ID = 1001L;
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-13T00:00:00Z"), ZoneOffset.UTC);

    private final AbacPolicyRepository repository = Mockito.mock(AbacPolicyRepository.class);
    private final PositiveIdGenerator idGenerator = Mockito.mock(PositiveIdGenerator.class);
    private final PermissionVersionRepository permissionVersionRepository =
            Mockito.mock(PermissionVersionRepository.class);
    private final AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);

    private final AbacPolicyUseCase useCase = new AbacPolicyUseCase(
            repository, idGenerator, FIXED_CLOCK, permissionVersionRepository, null, auditEventRecorder);

    private AbacPolicy policy(long id, String status) {
        return new AbacPolicy(id, TENANT_ID, "p1", "Policy 1", "user", "read",
                GrantEffect.ALLOW, 10, "true", null, status, 1L,
                FIXED_CLOCK.instant(), FIXED_CLOCK.instant());
    }

    @Test
    void createWithOperatorRecordsAuditEvent() {
        when(idGenerator.nextId()).thenReturn(88L);
        when(repository.save(any(AbacPolicy.class))).thenAnswer(inv -> inv.getArgument(0));

        AbacPolicy saved = useCase.create(
                TENANT_ID, "p1", "Policy 1", "user", "read",
                GrantEffect.ALLOW, 10, "true", null, 555L);

        assertThat(saved.id()).isEqualTo(88L);
        verify(auditEventRecorder).record(new AuditEvent(
                TENANT_ID,
                555L,
                "CREATE",
                "ABAC_POLICY",
                88L,
                null,
                null,
                null));
    }

    @Test
    void createWithoutOperatorRecordsNoAuditEvent() {
        when(idGenerator.nextId()).thenReturn(88L);
        when(repository.save(any(AbacPolicy.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.create(TENANT_ID, "p1", "Policy 1", "user", "read",
                GrantEffect.ALLOW, 10, "true", null);

        verify(repository).save(any(AbacPolicy.class));
        verify(auditEventRecorder, never()).record(any(AuditEvent.class));
    }

    @Test
    void updateStatusWithOperatorRecordsAuditEvent() {
        when(repository.updateStatus(TENANT_ID, 55L, "DISABLED")).thenReturn(true);
        when(repository.findById(TENANT_ID, 55L)).thenReturn(Optional.of(policy(55L, "DISABLED")));

        useCase.updateStatus(TENANT_ID, 55L, "DISABLED", 555L);

        verify(auditEventRecorder).record(new AuditEvent(
                TENANT_ID,
                555L,
                "UPDATE",
                "ABAC_POLICY",
                55L,
                null,
                null,
                null));
    }

    @Test
    void deleteWithOperatorRecordsAuditEvent() {
        when(repository.deleteById(TENANT_ID, 55L)).thenReturn(true);

        useCase.delete(TENANT_ID, 55L, 555L);

        verify(auditEventRecorder).record(new AuditEvent(
                TENANT_ID,
                555L,
                "DELETE",
                "ABAC_POLICY",
                55L,
                null,
                null,
                null));
    }

    @Test
    void deleteWithoutOperatorRecordsNoAuditEvent() {
        when(repository.deleteById(TENANT_ID, 55L)).thenReturn(true);

        useCase.delete(TENANT_ID, 55L);

        verify(repository).deleteById(TENANT_ID, 55L);
        verify(auditEventRecorder, never()).record(any(AuditEvent.class));
    }
}
