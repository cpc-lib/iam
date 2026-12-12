package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledAuthHistoryCleanupTaskTest {

    @Test
    void purgesAllThreeAuthHistoryTablesWithBoundedBatches() {
        AuthPersistenceMapper mapper = Mockito.mock(AuthPersistenceMapper.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);
        Instant expectedCutoff = Instant.parse("2026-11-10T00:00:00Z");

        when(mapper.deleteExpiredRefreshTokensBefore(eq(expectedCutoff), eq(100))).thenReturn(100, 12);
        when(mapper.deleteExpiredLoginSessionsBefore(eq(expectedCutoff), eq(100))).thenReturn(25);
        when(mapper.deleteTerminalLoginDeliveriesBefore(eq(expectedCutoff), eq(100))).thenReturn(8);

        ScheduledAuthHistoryCleanupTask task = new ScheduledAuthHistoryCleanupTask(
                mapper, null, fixedClock, Duration.ofDays(30), 100, 5, null);

        assertThat(task.purgeExpiredHistory()).isEqualTo(145);
    }

    @Test
    void skipsPurgeWhenLockBusy() {
        AuthPersistenceMapper mapper = Mockito.mock(AuthPersistenceMapper.class);
        DistributedLockPort busyLock = (key, lease) -> Optional.empty();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);

        ScheduledAuthHistoryCleanupTask task = new ScheduledAuthHistoryCleanupTask(
                mapper, null, fixedClock, Duration.ofDays(30), 100, 5, busyLock);

        assertThat(task.purgeExpiredHistory()).isZero();
        verify(mapper, never()).deleteExpiredRefreshTokensBefore(any(), eq(100));
    }
}
