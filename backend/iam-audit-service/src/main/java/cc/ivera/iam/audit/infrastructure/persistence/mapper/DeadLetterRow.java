package cc.ivera.iam.audit.infrastructure.persistence.mapper;

import java.time.Instant;

/** Flattened persistence row of {@code iam_mq_dead_letter}. */
public record DeadLetterRow(
        long id,
        Long tenantId,
        String queueName,
        String messageId,
        String originalQueue,
        String originalExchange,
        String routingKey,
        String eventType,
        String payload,
        String headersJson,
        String errorCode,
        String errorMessage,
        String messageStatus,
        int replayCount,
        String resolutionNote,
        Instant firstSeenAt,
        Instant lastSeenAt,
        Instant resolvedAt,
        Long resolvedBy,
        int version) {
}
