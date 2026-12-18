package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record NotificationMessageRow(
        long id,
        long tenantId,
        long recipientUserId,
        String category,
        String severity,
        String title,
        String content,
        String actionUrl,
        String channelType,
        String deliveryStatus,
        Instant readAt,
        Long createdBy,
        Instant createdAt) {
}
