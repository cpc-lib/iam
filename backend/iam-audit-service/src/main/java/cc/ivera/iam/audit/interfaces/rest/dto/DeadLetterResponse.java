package cc.ivera.iam.audit.interfaces.rest.dto;

import cc.ivera.iam.audit.domain.model.DeadLetterMessage;

import java.time.Instant;

/**
 * List row of the dead-letter ledger. Payload and raw headers are omitted on purpose:
 * the list may carry up to 200 records and both fields can be large.
 */
public record DeadLetterResponse(
        long id,
        Long tenantId,
        String queueName,
        String messageId,
        String originalQueue,
        String originalExchange,
        String routingKey,
        String eventType,
        String errorCode,
        String errorMessage,
        String status,
        int replayCount,
        String resolutionNote,
        Instant firstSeenAt,
        Instant lastSeenAt,
        Instant resolvedAt,
        Long resolvedBy,
        int version) {

    public static DeadLetterResponse from(DeadLetterMessage message) {
        return new DeadLetterResponse(
                message.id(),
                message.tenantId(),
                message.queueName(),
                message.messageId(),
                message.originalQueue(),
                message.originalExchange(),
                message.routingKey(),
                message.eventType(),
                message.errorCode(),
                message.errorMessage(),
                message.status().code(),
                message.replayCount(),
                message.resolutionNote(),
                message.firstSeenAt(),
                message.lastSeenAt(),
                message.resolvedAt(),
                message.resolvedBy(),
                message.version());
    }
}
