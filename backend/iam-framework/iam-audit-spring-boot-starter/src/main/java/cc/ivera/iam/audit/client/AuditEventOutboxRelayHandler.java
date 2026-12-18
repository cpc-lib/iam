package cc.ivera.iam.audit.client;

import cc.ivera.iam.common.mq.DomainEvent;
import cc.ivera.iam.common.mq.DomainEventGateway;
import cc.ivera.iam.outbox.OutboxEventHandler;
import cc.ivera.iam.outbox.OutboxNonRetryableException;
import cc.ivera.iam.outbox.model.OutboxEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Relay handler republishing unified audit envelopes to the domain exchange
 * (spec §14.2.7). Invalid envelopes are poison events: they are marked dead
 * without retry so a malformed audit fact can never loop the relay.
 */
public final class AuditEventOutboxRelayHandler implements OutboxEventHandler {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };

    private final DomainEventGateway gateway;
    private final ObjectMapper objectMapper;
    private final String exchange;

    public AuditEventOutboxRelayHandler(
            DomainEventGateway gateway,
            ObjectMapper objectMapper,
            String exchange) {
        this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        if (exchange == null || exchange.isBlank()) {
            throw new IllegalArgumentException("exchange must not be blank");
        }
        this.exchange = exchange;
    }

    @Override
    public String eventType() {
        return OutboxAuditEventRecorder.EVENT_TYPE;
    }

    @Override
    public int schemaVersion() {
        return OutboxAuditEventRecorder.SCHEMA_VERSION;
    }

    @Override
    public void handle(OutboxEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        Map<String, Object> payload;
        try {
            payload = objectMapper.readValue(event.payload(), MAP_TYPE);
        } catch (JsonProcessingException e) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_PAYLOAD", e);
        }
        validate(event, payload);
        gateway.publish(exchange, OutboxAuditEventRecorder.ROUTING_KEY, new DomainEvent(
                event.eventId(),
                event.eventType(),
                event.schemaVersion(),
                event.tenantId(),
                event.aggregateType(),
                event.aggregateId(),
                event.createdAt(),
                withoutNulls(payload)));
    }

    /** {@link DomainEvent} copies the payload immutably, which rejects null values. */
    private static Map<String, Object> withoutNulls(Map<String, Object> payload) {
        Map<String, Object> filtered = new LinkedHashMap<>();
        payload.forEach((key, value) -> {
            if (value != null) {
                filtered.put(key, value);
            }
        });
        return filtered;
    }

    private static void validate(OutboxEvent event, Map<String, Object> payload) {
        if (!OutboxAuditEventRecorder.AGGREGATE_TYPE.equals(event.aggregateType())) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_METADATA");
        }
        if (event.aggregateId() != event.eventId()) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_METADATA");
        }
        if (positiveLong(payload.get("tenantId")) != event.tenantId()) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_PAYLOAD");
        }
        positiveLong(payload.get("actorId"));
        positiveLong(payload.get("resourceId"));
        requireText(payload.get("action"), "action");
        requireText(payload.get("resourceType"), "resourceType");
        requireText(payload.get("sourceService"), "sourceService");
        Object occurredAt = payload.get("occurredAt");
        if (!(occurredAt instanceof String text) || text.isBlank()) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_PAYLOAD");
        }
        try {
            Instant.parse(text);
        } catch (DateTimeParseException e) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_PAYLOAD", e);
        }
    }

    private static long positiveLong(Object value) {
        if (value instanceof Number number) {
            long result = number.longValue();
            if (result > 0 && number.doubleValue() == (double) result) {
                return result;
            }
        }
        throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_PAYLOAD");
    }

    private static void requireText(Object value, String name) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw new OutboxNonRetryableException("INVALID_AUDIT_EVENT_PAYLOAD");
        }
    }
}
