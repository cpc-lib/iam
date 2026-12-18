package cc.ivera.iam.audit.infrastructure.mq;

import cc.ivera.iam.audit.application.command.AppendDeadLetterCommand;
import cc.ivera.iam.audit.application.service.AppendDeadLetterUseCase;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Archives every dead-lettered business message into the durable ledger before the
 * delivery is acknowledged, turning an opaque DLQ into an inspectable work queue.
 *
 * <p>Head-of-line safety: extraction is fully defensive (a malformed envelope is still
 * archived), and a persistence failure re-throws so the listener retry/backoff applies
 * instead of silently acknowledging a message we failed to record. The payload is
 * logged at ERROR level on that path so no evidence is lost even if the retries give up.</p>
 */
public final class DeadLetterArchiveListener {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterArchiveListener.class);

    private static final String HEADER_EVENT_TYPE = "iam-event-type";
    private static final String HEADER_TENANT_ID = "iam-tenant-id";
    private static final String HEADER_X_DEATH = "x-death";
    private static final String HEADER_FIRST_DEATH_REASON = "x-first-death-reason";
    private static final String HEADER_EXCEPTION_MESSAGE = "x-exception-message";

    /**
     * Sentinel tenant used when the {@code iam-tenant-id} header is missing or non-decimal.
     * Global operational messages carry no tenant; without a non-null shard key the
     * {@code TENANT_HASH} router would reject the write (§10.9.3 item 5). {@code 0 % N = 0}
     * routes deterministically to {@code ds0}, which is Fail-Closed safe and keeps the
     * message queryable under the admin broadcast path.
     */
    private static final long FALLBACK_TENANT_ID = DeadLetterMessage.SYSTEM_TENANT_ID;

    private final AppendDeadLetterUseCase appendDeadLetterUseCase;
    private final ObjectMapper objectMapper;

    public DeadLetterArchiveListener(
            AppendDeadLetterUseCase appendDeadLetterUseCase,
            ObjectMapper objectMapper) {
        this.appendDeadLetterUseCase = Objects.requireNonNull(appendDeadLetterUseCase);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @RabbitListener(queues = "#{@iamDeadLetterQueues.names()}")
    public void onDeadLetter(Message message) {
        Objects.requireNonNull(message, "message must not be null");
        String queueName = message.getMessageProperties().getConsumerQueue();
        AppendDeadLetterCommand command = toCommand(message, queueName);
        try {
            boolean inserted = appendDeadLetterUseCase.append(command);
            if (!inserted) {
                log.debug("dead letter already archived: queue={} messageId={}",
                        command.queueName(), command.messageId());
            } else {
                log.warn("archived dead letter: queue={} messageId={} originalQueue={} routingKey={}",
                        command.queueName(), command.messageId(),
                        command.originalQueue(), command.routingKey());
            }
        } catch (RuntimeException exception) {
            log.error("failed to archive dead letter: queue={} messageId={} payload={}",
                    command.queueName(), command.messageId(), command.payload(), exception);
            throw exception;
        }
    }

    private AppendDeadLetterCommand toCommand(Message message, String queueName) {
        Map<String, Object> headers = message.getMessageProperties().getHeaders();
        Map<String, Object> death = firstDeath(headers);

        String messageId = text(message.getMessageProperties().getMessageId());
        if (messageId == null) {
            messageId = "auto-" + UUID.randomUUID();
        }
        String payload = new String(message.getBody(), StandardCharsets.UTF_8);
        String routingKey = firstRoutingKey(death);
        if (routingKey == null) {
            routingKey = text(headers.get(HEADER_EVENT_TYPE));
        }

        Long tenantId = positiveLong(headers.get(HEADER_TENANT_ID));
        return new AppendDeadLetterCommand(
                tenantId != null ? tenantId : FALLBACK_TENANT_ID,
                queueName == null || queueName.isBlank() ? "unknown" : queueName,
                messageId,
                text(death.get("queue")),
                text(death.get("exchange")),
                routingKey,
                text(headers.get(HEADER_EVENT_TYPE)),
                payload,
                headersJson(headers),
                text(headers.get(HEADER_FIRST_DEATH_REASON)),
                text(headers.get(HEADER_EXCEPTION_MESSAGE)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstDeath(Map<String, Object> headers) {
        Object death = headers.get(HEADER_X_DEATH);
        if (death instanceof List<?> entries && !entries.isEmpty() && entries.get(0) instanceof Map<?, ?> first) {
            return (Map<String, Object>) first;
        }
        return Map.of();
    }

    private static String firstRoutingKey(Map<String, Object> death) {
        Object routingKeys = death.get("routing-keys");
        if (routingKeys instanceof List<?> keys && !keys.isEmpty()) {
            return text(keys.get(0));
        }
        return null;
    }

    /**
     * Persists the non-broker headers ({@code x-death}/{@code x-first-death}/{@code x-exception-*}
     * are stripped) so a replay can restore consumer-visible metadata such as
     * {@code iam-event-id} or {@code iam-schema-version}.
     */
    private String headersJson(Map<String, Object> headers) {
        Map<String, Object> replayable = new LinkedHashMap<>();
        headers.forEach((name, value) -> {
            if (name == null || name.startsWith("x-")) {
                return;
            }
            replayable.put(name, value);
        });
        if (replayable.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(replayable);
        } catch (Exception exception) {
            log.warn("dropping unserializable dead letter headers: {}", exception.getMessage());
            return null;
        }
    }

    private static String text(Object value) {
        if (value instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    private static Long positiveLong(Object value) {
        if (value instanceof Number number) {
            long parsed = number.longValue();
            return parsed > 0 ? parsed : null;
        }
        if (value instanceof String text) {
            try {
                long parsed = Long.parseLong(text.trim());
                return parsed > 0 ? parsed : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
