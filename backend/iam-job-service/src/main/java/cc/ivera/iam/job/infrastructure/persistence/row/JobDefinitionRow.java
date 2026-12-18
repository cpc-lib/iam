package cc.ivera.iam.job.infrastructure.persistence.row;

import java.time.Instant;

public record JobDefinitionRow(
        long id,
        String jobCode,
        String jobName,
        String description,
        String cronExpression,
        String status,
        Instant createdAt,
        Instant updatedAt,
        Instant lastExecutionTime) {
}
