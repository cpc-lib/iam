package cc.ivera.iam.job.infrastructure.persistence.row;

import java.time.Instant;

public record JobExecutionLogRow(
        long id,
        String jobCode,
        String executionId,
        long initiatorTenantId,
        String status,
        Instant startTime,
        Instant endTime,
        int itemsProcessed,
        int itemsConverged,
        String errorMessage,
        Instant createdAt) {
}
