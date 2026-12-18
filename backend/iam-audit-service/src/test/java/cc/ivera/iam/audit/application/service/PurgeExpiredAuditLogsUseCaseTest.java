package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditRetentionPolicyRepository;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PurgeExpiredAuditLogsUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-13T03:30:00Z");

    private AuditRetentionPolicyRepository repository;
    private PurgeExpiredAuditLogsUseCase useCase;

    @BeforeEach
    void setUp() {
        repository = mock(AuditRetentionPolicyRepository.class);
        useCase = new PurgeExpiredAuditLogsUseCase(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void neverDeletesWhenNoTenantHasRetentionPolicy() {
        when(repository.findAll()).thenReturn(List.of());

        assertThat(useCase.purge()).isZero();
        verify(repository, never()).deleteExpiredBatch(anyLong(), any(), anyInt());
    }

    @Test
    void deletesExpiredRowsInBatchesUntilAPartialBatch() {
        when(repository.findAll()).thenReturn(List.of(policy(7L, 180)));
        when(repository.deleteExpiredBatch(eq(7L), any(), eq(1000)))
                .thenReturn(1000, 1000, 250);

        assertThat(useCase.purge()).isEqualTo(2250L);

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(repository, times(3)).deleteExpiredBatch(eq(7L), cutoff.capture(), eq(1000));
        assertThat(cutoff.getValue()).isEqualTo(NOW.minus(180, ChronoUnit.DAYS));
    }

    @Test
    void stopsAfterTenBatchesPerTenantEvenWhenRowsRemain() {
        when(repository.findAll()).thenReturn(List.of(policy(7L, 200)));
        when(repository.deleteExpiredBatch(eq(7L), any(), eq(1000))).thenReturn(1000);

        assertThat(useCase.purge()).isEqualTo(10_000L);
        verify(repository).findAll();
        verify(repository, times(10)).deleteExpiredBatch(eq(7L), any(), eq(1000));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void appliesEachTenantsOwnRetentionBoundary() {
        when(repository.findAll()).thenReturn(List.of(policy(7L, 180), policy(8L, 365)));
        when(repository.deleteExpiredBatch(anyLong(), any(), anyInt())).thenReturn(0);

        assertThat(useCase.purge()).isZero();

        verify(repository).deleteExpiredBatch(eq(7L), eq(NOW.minus(180, ChronoUnit.DAYS)), eq(1000));
        verify(repository).deleteExpiredBatch(eq(8L), eq(NOW.minus(365, ChronoUnit.DAYS)), eq(1000));
    }

    private static AuditRetentionPolicy policy(long tenantId, int retentionDays) {
        return new AuditRetentionPolicy(tenantId, retentionDays, 2001L, NOW, 0L);
    }
}
