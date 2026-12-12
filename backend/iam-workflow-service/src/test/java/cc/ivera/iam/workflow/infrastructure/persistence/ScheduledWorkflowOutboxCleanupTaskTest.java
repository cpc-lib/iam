package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;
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

class ScheduledWorkflowOutboxCleanupTaskTest {

    @Test
    void purgesSentCallbackOutboxRowsInBoundedBatches() {
        WorkflowPersistenceMapper mapper = Mockito.mock(WorkflowPersistenceMapper.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);
        Instant expectedCutoff = Instant.parse("2026-12-03T10:00:00Z");

        when(mapper.deleteSentOutboxBefore(eq(expectedCutoff), eq(100)))
                .thenReturn(100)
                .thenReturn(17);

        ScheduledWorkflowOutboxCleanupTask task = new ScheduledWorkflowOutboxCleanupTask(
                mapper, null, fixedClock, Duration.ofDays(7), 100, 10);

        int deleted = task.purgeSentCallbacks();
        assertThat(deleted).isEqualTo(117);
        verify(mapper, times(2)).deleteSentOutboxBefore(eq(expectedCutoff), eq(100));
    }

    @Test
    void skipsPurgeWhenLockHeldByAnotherInstance() {
        WorkflowPersistenceMapper mapper = Mockito.mock(WorkflowPersistenceMapper.class);
        DistributedLockPort busyLock = (key, lease) -> Optional.empty();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);

        ScheduledWorkflowOutboxCleanupTask task = new ScheduledWorkflowOutboxCleanupTask(
                mapper, busyLock, fixedClock, Duration.ofDays(7), 100, 10);

        assertThat(task.purgeSentCallbacks()).isZero();
        verify(mapper, never()).deleteSentOutboxBefore(any(), eq(100));
    }
}
