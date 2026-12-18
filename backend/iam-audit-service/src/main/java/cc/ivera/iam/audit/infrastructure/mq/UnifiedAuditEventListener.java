package cc.ivera.iam.audit.infrastructure.mq;

import cc.ivera.iam.audit.application.command.RecordSourcedAuditLogCommand;
import cc.ivera.iam.audit.application.service.RecordSourcedAuditLogUseCase;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Objects;

/**
 * Consumes unified audit events relayed from business services via the outbox
 * (spec §14.2.7) and persists them on the tenant hash chain. Invalid envelopes
 * are poison messages and are rejected without requeue; persistence failures
 * that can never succeed (constraint violations, invalid arguments) are also
 * rejected without requeue while transient failures stay retryable.
 */
public final class UnifiedAuditEventListener {

    public static final String ROUTING_KEY = "iam.audit.event";

    private static final String AGGREGATE_TYPE = "AUDIT_EVENT";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_TRACE_ID_LENGTH = 64;
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };
    private static final Logger log = LoggerFactory.getLogger(UnifiedAuditEventListener.class);

    private final RecordSourcedAuditLogUseCase useCase;
    private final ObjectMapper objectMapper;

    public UnifiedAuditEventListener(
            RecordSourcedAuditLogUseCase useCase,
            ObjectMapper objectMapper) {
        this.useCase = Objects.requireNonNull(useCase);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @RabbitListener(queues = "${iam.audit.unified.queue:iam.audit.unified}")
    public void onMessage(Message message) {
        RecordSourcedAuditLogCommand command;
        try {
            command = decode(message);
        } catch (IllegalArgumentException | NullPointerException | JsonProcessingException e) {
            log.warn("rejecting invalid unified audit event: {}", e.getMessage());
            throw new AmqpRejectAndDontRequeueException("INVALID_UNIFIED_AUDIT_EVENT", e);
        }

        try {
            boolean inserted = useCase.record(command);
            if (!inserted) {
                log.debug("ignored duplicate unified audit event {}:{}",
                        command.sourceService(), command.sourceEventId());
            }
        } catch (DataIntegrityViolationException | IllegalArgumentException e) {
            log.warn("rejecting unrecoverable unified audit event {}:{}: {}",
                    command.sourceService(), command.sourceEventId(), e.getMessage());
            throw new AmqpRejectAndDontRequeueException("UNRECOVERABLE_UNIFIED_AUDIT_EVENT", e);
        }
    }

    private RecordSourcedAuditLogCommand decode(Message message) throws JsonProcessingException {
        Objects.requireNonNull(message, "message must not be null");
        String routingKey = requiredText(message.getMessageProperties().getReceivedRoutingKey(), "routingKey");
        if (!ROUTING_KEY.equals(routingKey)) {
            throw new IllegalArgumentException("routingKey must be " + ROUTING_KEY);
        }
        String eventType = requiredHeaderText(message, "iam-event-type");
        if (!eventType.equals(routingKey)) {
            throw new IllegalArgumentException("iam-event-type must match routingKey");
        }

        long eventId = requiredPositiveLong(header(message, "iam-event-id"), "iam-event-id");
        long schemaVersion = requiredPositiveLong(header(message, "iam-schema-version"), "iam-schema-version");
        if (schemaVersion != SCHEMA_VERSION) {
            throw new IllegalArgumentException("unsupported iam-schema-version: " + schemaVersion);
        }
        long headerTenantId = requiredPositiveLong(header(message, "iam-tenant-id"), "iam-tenant-id");
        String aggregateType = requiredHeaderText(message, "iam-aggregate-type");
        if (!AGGREGATE_TYPE.equals(aggregateType)) {
            throw new IllegalArgumentException("iam-aggregate-type must be " + AGGREGATE_TYPE);
        }

        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        Map<String, Object> payload = objectMapper.readValue(body, MAP_TYPE);
        long tenantId = requiredPositiveLong(payload.get("tenantId"), "tenantId");
        long actorId = requiredPositiveLong(payload.get("actorId"), "actorId");
        String action = requiredText(payload.get("action"), "action");
        String resourceType = requiredText(payload.get("resourceType"), "resourceType");
        long resourceId = requiredPositiveLong(payload.get("resourceId"), "resourceId");
        String sourceService = requiredText(payload.get("sourceService"), "sourceService");
        Instant occurredAt = requiredInstant(payload.get("occurredAt"), "occurredAt");
        String detail = optionalDetail(payload.get("detail"));
        String traceId = optionalTraceId(payload.get("traceId"));

        if (headerTenantId != tenantId) {
            throw new IllegalArgumentException("iam-tenant-id must match payload tenantId");
        }

        return new RecordSourcedAuditLogCommand(
                sourceService,
                eventId,
                tenantId,
                actorId,
                action,
                resourceType,
                resourceId,
                detail,
                traceId,
                occurredAt);
    }

    private String optionalDetail(Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof Map<?, ?> detail)) {
            throw new IllegalArgumentException("detail must be a JSON object");
        }
        try {
            return objectMapper.writeValueAsString(detail);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("detail is not serializable", e);
        }
    }

    private static String optionalTraceId(Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("traceId must be a non-empty string");
        }
        if (text.length() > MAX_TRACE_ID_LENGTH) {
            throw new IllegalArgumentException(
                    "traceId must be at most " + MAX_TRACE_ID_LENGTH + " characters");
        }
        return text;
    }

    private static Object header(Message message, String name) {
        Object value = message.getMessageProperties().getHeaders().get(name);
        if (value == null) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    private static String requiredHeaderText(Message message, String name) {
        return requiredText(header(message, name), name);
    }

    private static String requiredText(Object value, String name) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(name + " must be a non-empty string");
        }
        return text;
    }

    private static long requiredPositiveLong(Object value, String name) {
        if (value instanceof Number number) {
            long result = number.longValue();
            if (result > 0 && number.doubleValue() == (double) result) {
                return result;
            }
        } else if (value instanceof String text) {
            try {
                long result = Long.parseLong(text.trim());
                if (result > 0) {
                    return result;
                }
            } catch (NumberFormatException ignored) {
                // Report the common validation message below.
            }
        }
        throw new IllegalArgumentException(name + " must be a positive integer");
    }

    private static Instant requiredInstant(Object value, String name) {
        try {
            return Instant.parse(requiredText(value, name));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(name + " must be an ISO-8601 instant");
        }
    }
}
