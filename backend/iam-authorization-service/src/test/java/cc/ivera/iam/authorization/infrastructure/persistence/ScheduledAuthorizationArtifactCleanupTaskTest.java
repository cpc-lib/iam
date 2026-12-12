package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationArtifactMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScheduledAuthorizationArtifactCleanupTask} (DEF-095).
 */
class ScheduledAuthorizationArtifactCleanupTaskTest {

    private static final Instant NOW = Instant.parse("2026-12-10T18:00:00Z");

    @Test
    void purgesAllThreeArtifactTablesInBoundedBatches() {
        AuthorizationArtifactMapper mapper = Mockito.mock(AuthorizationArtifactMapper.class);
        when(mapper.deleteExpiredDataPredicateArtifacts(NOW, 50)).thenReturn(50, 12);
        when(mapper.deleteExpiredFieldReadPlanArtifacts(NOW, 50)).thenReturn(7);
        when(mapper.deleteExpiredFieldWritePlanArtifacts(NOW, 50)).thenReturn(0);

        PlatformTransactionManager tx = Mockito.mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> new SimpleTransactionStatus());
        Mockito.doNothing().when(tx).commit(any(TransactionStatus.class));

        ScheduledAuthorizationArtifactCleanupTask task = new ScheduledAuthorizationArtifactCleanupTask(
                mapper, tx, Clock.fixed(NOW, ZoneOffset.UTC), 50, 5, null);

        int deleted = task.purgeExpired();
        assertThat(deleted).isEqualTo(69);
        verify(mapper, times(2)).deleteExpiredDataPredicateArtifacts(NOW, 50);
        verify(mapper, times(1)).deleteExpiredFieldReadPlanArtifacts(NOW, 50);
        verify(mapper, times(1)).deleteExpiredFieldWritePlanArtifacts(NOW, 50);
    }
}
