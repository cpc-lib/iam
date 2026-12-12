package cc.ivera.iam.audit.application.command;

import java.util.Objects;

/**
 * Raw dead-letter envelope captured from the broker before it is archived.
 * {@code originalExchange}/{@code routingKey} come from the broker {@code x-death}
 * header; they are what makes a later replay re-enter the same routing path.
 */
public record AppendDeadLetterCommand(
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
        String errorMessage) {

    public AppendDeadLetterCommand {
        Objects.requireNonNull(queueName, "queueName must not be null");
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(payload, "payload must not be null");
    }
}
