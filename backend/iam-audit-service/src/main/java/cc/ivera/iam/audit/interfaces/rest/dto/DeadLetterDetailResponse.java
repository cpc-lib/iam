package cc.ivera.iam.audit.interfaces.rest.dto;

import cc.ivera.iam.audit.domain.model.DeadLetterMessage;

import java.time.Instant;

/** Dead-letter detail including the archived payload and replayable headers. */
public record DeadLetterDetailResponse(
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
        String payload,
        String headersJson,
        Instant firstSeenAt,
        Instant lastSeenAt,
        Instant resolvedAt,
        Long resolvedBy,
        int version) {

    public static DeadLetterDetailResponse from(DeadLetterMessage message) {
        return new DeadLetterDetailResponse(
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
                message.payload(),
                message.headersJson(),
                message.firstSeenAt(),
                message.lastSeenAt(),
                message.resolvedAt(),
                message.resolvedBy(),
                message.version());
    }
}
