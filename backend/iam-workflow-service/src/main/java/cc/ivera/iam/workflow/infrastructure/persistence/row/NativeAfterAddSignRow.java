package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record NativeAfterAddSignRow(
        long id,
        long tenantId,
        String processInstanceId,
        long sourceNodeInstId,
        int seqNo,
        String injectedActivityId,
        String injectedName,
        String assigneeUserId,
        int consumed,
        Instant createdAt) {
}
