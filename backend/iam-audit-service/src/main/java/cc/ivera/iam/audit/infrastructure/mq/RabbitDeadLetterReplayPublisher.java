package cc.ivera.iam.audit.infrastructure.mq;

import cc.ivera.iam.audit.application.port.out.DeadLetterReplayPublisher;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterReplayUnavailableException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Republishes an archived dead letter on its original exchange/routing key.
 *
 * <p>Replaying through the original exchange (not the default exchange) is required:
 * consumers validate {@code receivedRoutingKey} against {@code iam-event-type}, so a
 * replay that changed the routing key would be rejected as a poison message again.
 * Missing exchange/routing key is refused upstream ({@code isReplayable()}), and an
 * unavailable exchange throws instead of silently dropping the message.</p>
 */
public final class RabbitDeadLetterReplayPublisher implements DeadLetterReplayPublisher {

    private static final Logger log = LoggerFactory.getLogger(RabbitDeadLetterReplayPublisher.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public RabbitDeadLetterReplayPublisher(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.rabbitTemplate = Objects.requireNonNull(rabbitTemplate);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Override
    public void publish(DeadLetterMessage message) {
        Objects.requireNonNull(message, "message must not be null");
        String exchange = message.originalExchange();
        String routingKey = message.routingKey();
        if (exchange == null || routingKey == null) {
            throw new IllegalStateException("dead letter " + message.id() + " is not replayable");
        }
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setMessageId(message.messageId());
        restoreHeaders(message.headersJson(), properties);

        try {
            rabbitTemplate.send(exchange, routingKey, new Message(
                    message.payload().getBytes(StandardCharsets.UTF_8), properties));
        } catch (AmqpException exception) {
            log.error("dead letter replay publish failed: id={} exchange={} routingKey={}",
                    message.id(), exchange, routingKey, exception);
            throw new DeadLetterReplayUnavailableException(
                    "IAM_DEAD_LETTER_REPLAY_UNAVAILABLE", exception);
        }
        log.info("replayed dead letter: id={} exchange={} routingKey={} originalQueue={}",
                message.id(), exchange, routingKey, message.originalQueue());
    }

    private void restoreHeaders(String headersJson, MessageProperties properties) {
        if (headersJson == null || headersJson.isBlank()) {
            return;
        }
        try {
            Map<String, Object> headers = objectMapper.readValue(headersJson, MAP_TYPE);
            Map<String, Object> restored = new LinkedHashMap<>();
            headers.forEach((name, value) -> {
                if (name != null && !name.startsWith("x-")) {
                    restored.put(name, value);
                }
            });
            properties.getHeaders().putAll(restored);
        } catch (Exception exception) {
            throw new DeadLetterReplayUnavailableException(
                    "IAM_DEAD_LETTER_REPLAY_HEADER_INVALID", exception);
        }
    }
}
