package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record StoredLoginDeliveryRow(
        long tenantId,
        long userId,
        long sessionId,
        String requestId,
        String deliveryStatus,
        Instant confirmBefore) {
}
