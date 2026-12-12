package cc.ivera.iam.idempotency;

import cc.ivera.iam.idempotency.mapper.IdempotencyPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScheduledIdempotencyCleanupTask} (DEF-095).
 */
class ScheduledIdempotencyCleanupTaskTest {

    private static final Instant NOW = Instant.parse("2026-12-10T18:00:00Z");

    @Test
    void drainsExpiredRecordsInBoundedBatchesAndStopsOnPartialBatch() {
        IdempotencyPersistenceMapper mapper = Mockito.mock(IdempotencyPersistenceMapper.class);
        PlatformTransactionManager txManager = stubTxManager();
        when(mapper.deleteExpiredBefore(NOW, 100)).thenReturn(100, 35);

        ScheduledIdempotencyCleanupTask task = new ScheduledIdempotencyCleanupTask(
                mapper, txManager, Clock.fixed(NOW, ZoneOffset.UTC), 100, 5, null, "iam-identity");

        int deleted = task.purgeExpired();
        assertThat(deleted).isEqualTo(135);
        verify(mapper, times(2)).deleteExpiredBefore(NOW, 100);
    }

    @Test
    void skipsExecutionWhenDistributedLockIsHeldByAnotherReplica() {
        IdempotencyPersistenceMapper mapper = Mockito.mock(IdempotencyPersistenceMapper.class);
        DistributedLockPort busyLock = (key, leaseDuration) -> Optional.empty();

        ScheduledIdempotencyCleanupTask task = new ScheduledIdempotencyCleanupTask(
                mapper, stubTxManager(), Clock.fixed(NOW, ZoneOffset.UTC), 100, 5, busyLock, "iam-auth");

        task.scheduledCleanup();
        verifyNoInteractions(mapper);
    }

    private static PlatformTransactionManager stubTxManager() {
        PlatformTransactionManager tx = Mockito.mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> new SimpleTransactionStatus());
        Mockito.doNothing().when(tx).commit(any(TransactionStatus.class));
        Mockito.doNothing().when(tx).rollback(any(TransactionStatus.class));
        return tx;
    }
}
