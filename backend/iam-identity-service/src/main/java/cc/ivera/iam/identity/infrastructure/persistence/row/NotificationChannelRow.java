package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record NotificationChannelRow(
        long id,
        long tenantId,
        String channelType,
        String channelName,
        String endpointUrl,
        boolean enabled,
        String quietHoursStart,
        String quietHoursEnd,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt) {
}
