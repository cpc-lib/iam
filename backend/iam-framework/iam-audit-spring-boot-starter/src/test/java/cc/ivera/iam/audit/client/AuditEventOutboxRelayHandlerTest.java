package cc.ivera.iam.audit.client;

import cc.ivera.iam.common.mq.DomainEvent;
import cc.ivera.iam.common.mq.DomainEventGateway;
import cc.ivera.iam.outbox.OutboxNonRetryableException;
import cc.ivera.iam.outbox.model.OutboxEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

final class AuditEventOutboxRelayHandlerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-13T08:30:00Z");

    private final DomainEventGateway gateway = mock(DomainEventGateway.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AuditEventOutboxRelayHandler handler = new AuditEventOutboxRelayHandler(
            gateway, objectMapper, "iam.domain.events");

    @Test
    void declaresAuditEventType() {
        assertEquals("iam.audit.event", handler.eventType());
        assertEquals(1, handler.schemaVersion());
    }

    @Test
    void republishesValidEnvelope() {
        OutboxEvent event = outboxEvent(validPayload());

        handler.handle(event);

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(gateway).publish(
                org.mockito.ArgumentMatchers.eq("iam.domain.events"),
                org.mockito.ArgumentMatchers.eq("iam.audit.event"),
                captor.capture());
        DomainEvent published = captor.getValue();
        assertEquals(77L, published.eventId());
        assertEquals(2L, published.tenantId());
        assertEquals("AUDIT_EVENT", published.aggregateType());
        assertEquals("DISABLE", published.payload().get("action"));
    }

    @Test
    void rejectsWrongAggregateType() {
        OutboxEvent event = new OutboxEvent(
                77L, 77L, 2L, "OTHER", 77L, 1L,
                "iam.audit.event", 1, validPayload(), 0, CREATED_AT);
        assertThrows(OutboxNonRetryableException.class, () -> handler.handle(event));
    }

    @Test
    void rejectsAggregateIdMismatch() {
        OutboxEvent event = new OutboxEvent(
                77L, 77L, 2L, "AUDIT_EVENT", 78L, 1L,
                "iam.audit.event", 1, validPayload(), 0, CREATED_AT);
        assertThrows(OutboxNonRetryableException.class, () -> handler.handle(event));
    }

    @Test
    void rejectsTenantMismatch() {
        OutboxEvent event = outboxEvent(validPayload().replace("\"tenantId\":2", "\"tenantId\":5"));
        assertThrows(OutboxNonRetryableException.class, () -> handler.handle(event));
    }

    @Test
    void rejectsMalformedPayload() {
        OutboxEvent event = new OutboxEvent(
                77L, 77L, 2L, "AUDIT_EVENT", 77L, 1L,
                "iam.audit.event", 1, "{not-json", 0, CREATED_AT);
        assertThrows(OutboxNonRetryableException.class, () -> handler.handle(event));
    }

    @Test
    void rejectsMissingRequiredFields() {
        OutboxEvent event = outboxEvent("{\"tenantId\":2}");
        assertThrows(OutboxNonRetryableException.class, () -> handler.handle(event));
    }

    private static OutboxEvent outboxEvent(String payload) {
        return new OutboxEvent(
                77L, 77L, 2L, "AUDIT_EVENT", 77L, 1L,
                "iam.audit.event", 1, payload, 0, CREATED_AT);
    }

    private static String validPayload() {
        return "{\"tenantId\":2,\"actorId\":3,\"action\":\"DISABLE\",\"resourceType\":\"USER\","
                + "\"resourceId\":9,\"detail\":null,\"traceId\":null,"
                + "\"occurredAt\":\"2026-12-13T08:30:00Z\",\"sourceService\":\"iam-identity-service\"}";
    }
}
