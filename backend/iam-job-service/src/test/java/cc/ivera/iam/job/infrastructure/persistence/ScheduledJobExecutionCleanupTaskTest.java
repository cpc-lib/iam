package cc.ivera.iam.job.infrastructure.persistence;

import cc.ivera.iam.job.infrastructure.persistence.mapper.JobPersistenceMapper;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledJobExecutionCleanupTaskTest {

    @Test
    void purgesExpiredJobExecutionLogsInBoundedBatches() {
        JobPersistenceMapper mapper = Mockito.mock(JobPersistenceMapper.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);
        Instant expectedCutoff = Instant.parse("2026-11-10T00:00:00Z");

        when(mapper.deleteExecutionLogsBefore(eq(expectedCutoff), eq(200)))
                .thenReturn(200)
                .thenReturn(42);

        ScheduledJobExecutionCleanupTask task = new ScheduledJobExecutionCleanupTask(
                mapper, null, fixedClock, Duration.ofDays(30), 200, 10);

        int deleted = task.purgeExpiredExecutionLogs();
        assertThat(deleted).isEqualTo(242);
        verify(mapper, times(2)).deleteExecutionLogsBefore(eq(expectedCutoff), eq(200));
    }

    @Test
    void skipsCleanupWhenLockIsHeldByAnotherReplica() {
        JobPersistenceMapper mapper = Mockito.mock(JobPersistenceMapper.class);
        DistributedLockPort busyLock = (key, lease) -> Optional.empty();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);

        ScheduledJobExecutionCleanupTask task = new ScheduledJobExecutionCleanupTask(
                mapper, busyLock, fixedClock, Duration.ofDays(30), 200, 10);

        int deleted = task.purgeExpiredExecutionLogs();
        assertThat(deleted).isZero();
        verify(mapper, never()).deleteExecutionLogsBefore(any(), eq(200));
    }
}
