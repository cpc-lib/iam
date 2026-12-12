package cc.ivera.iam.outbox;

import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.outbox.mapper.OutboxPersistenceMapper;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledOutboxCleanupTaskTest {

    @Test
    void purgesPublishedEventsInBoundedBatchesAndStopsWhenPartialBatchReturned() {
        OutboxPersistenceMapper mapper = Mockito.mock(OutboxPersistenceMapper.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);
        Instant expectedCutoff = Instant.parse("2026-12-03T12:00:00Z");

        when(mapper.deletePublishedBefore(eq(expectedCutoff), eq(100)))
                .thenReturn(100)
                .thenReturn(35);

        ScheduledOutboxCleanupTask task = new ScheduledOutboxCleanupTask(
                mapper, null, fixedClock, Duration.ofDays(7), 100, 10);

        int deleted = task.purgePublishedEvents();
        assertThat(deleted).isEqualTo(135);
        verify(mapper, times(2)).deletePublishedBefore(eq(expectedCutoff), eq(100));
    }

    @Test
    void skipsCleanupWhenDistributedLockNotAcquired() {
        OutboxPersistenceMapper mapper = Mockito.mock(OutboxPersistenceMapper.class);
        DistributedLockPort busyLock = (key, leaseDuration) -> Optional.empty();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);

        ScheduledOutboxCleanupTask task = new ScheduledOutboxCleanupTask(
                mapper, busyLock, fixedClock, Duration.ofDays(7), 100, 10);

        int deleted = task.purgePublishedEvents();
        assertThat(deleted).isZero();
        verify(mapper, never()).deletePublishedBefore(any(), eq(100));
    }
}
