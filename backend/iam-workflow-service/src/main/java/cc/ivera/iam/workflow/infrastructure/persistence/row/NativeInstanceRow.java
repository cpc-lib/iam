package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record NativeInstanceRow(
        long id,
        long tenantId,
        String processInstanceId,
        String processDefId,
        String processDefKey,
        int defVersion,
        String businessKey,
        long applicantUserId,
        String status,
        String variablesJson,
        String completedFlowsJson,
        Instant startedAt,
        Instant completedAt,
        long version) {
}
