package cc.ivera.iam.audit.client;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.outbox.OutboxWriter;
import cc.ivera.iam.outbox.model.OutboxEventToAppend;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

final class OutboxAuditEventRecorderTest {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };
    private static final Instant NOW = Instant.parse("2026-12-13T08:30:00Z");

    private final OutboxWriter outboxWriter = mock(OutboxWriter.class);
    private final PositiveIdGenerator idGenerator = mock(PositiveIdGenerator.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final OutboxAuditEventRecorder recorder = new OutboxAuditEventRecorder(
            outboxWriter, idGenerator, objectMapper, clock, "iam-identity-service");

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void appendsEnvelopeWithinCallerTransaction() throws Exception {
        when(idGenerator.nextId()).thenReturn(77L);
        AuditEvent event = new AuditEvent(
                2, 3, "DISABLE", "USER", 9, Map.of("reason", "JML"), null, null);

        recorder.record(event);

        ArgumentCaptor<OutboxEventToAppend> captor = ArgumentCaptor.forClass(OutboxEventToAppend.class);
        verify(outboxWriter).append(captor.capture());
        OutboxEventToAppend appended = captor.getValue();
        assertEquals(77L, appended.id());
        assertEquals(77L, appended.eventId());
        assertEquals(2L, appended.tenantId());
        assertEquals(OutboxAuditEventRecorder.AGGREGATE_TYPE, appended.aggregateType());
        assertEquals(77L, appended.aggregateId());
        assertEquals(1L, appended.aggregateVersion());
        assertEquals(OutboxAuditEventRecorder.EVENT_TYPE, appended.eventType());
        assertEquals(OutboxAuditEventRecorder.SCHEMA_VERSION, appended.schemaVersion());
        assertEquals(NOW, appended.occurredAt());

        Map<String, Object> payload = objectMapper.readValue(appended.payload(), MAP_TYPE);
        assertEquals(2, ((Number) payload.get("tenantId")).intValue());
        assertEquals(3, ((Number) payload.get("actorId")).intValue());
        assertEquals("DISABLE", payload.get("action"));
        assertEquals("USER", payload.get("resourceType"));
        assertEquals(9, ((Number) payload.get("resourceId")).intValue());
        assertEquals("JML", ((Map<?, ?>) payload.get("detail")).get("reason"));
        assertEquals(NOW.toString(), payload.get("occurredAt"));
        assertEquals("iam-identity-service", payload.get("sourceService"));
        assertNull(payload.get("traceId"));
    }

    @Test
    void fallsBackToMdcTraceIdWhenAbsent() throws Exception {
        when(idGenerator.nextId()).thenReturn(78L);
        MDC.put(TraceContextConstants.MDC_TRACE_ID, "trace-from-mdc");

        recorder.record(new AuditEvent(2, 3, "CREATE", "ROLE", 9, null, null, null));

        ArgumentCaptor<OutboxEventToAppend> captor = ArgumentCaptor.forClass(OutboxEventToAppend.class);
        verify(outboxWriter).append(captor.capture());
        Map<String, Object> payload = objectMapper.readValue(captor.getValue().payload(), MAP_TYPE);
        assertEquals("trace-from-mdc", payload.get("traceId"));
    }

    @Test
    void keepsExplicitOccurredAtAndTraceId() throws Exception {
        when(idGenerator.nextId()).thenReturn(79L);
        Instant occurredAt = Instant.parse("2026-12-12T00:00:00Z");

        recorder.record(new AuditEvent(
                2, 3, "CREATE", "ROLE", 9, null, "explicit-trace", occurredAt));

        ArgumentCaptor<OutboxEventToAppend> captor = ArgumentCaptor.forClass(OutboxEventToAppend.class);
        verify(outboxWriter).append(captor.capture());
        assertEquals(occurredAt, captor.getValue().occurredAt());
        Map<String, Object> payload = objectMapper.readValue(captor.getValue().payload(), MAP_TYPE);
        assertEquals("explicit-trace", payload.get("traceId"));
        assertEquals(occurredAt.toString(), payload.get("occurredAt"));
    }

    @Test
    void rejectsOversizedDetail() {
        when(idGenerator.nextId()).thenReturn(80L);
        AuditEvent event = new AuditEvent(
                2, 3, "CREATE", "ROLE", 9, Map.of("blob", "x".repeat(9000)), null, null);
        assertThrows(IllegalArgumentException.class, () -> recorder.record(event));
        verify(outboxWriter, org.mockito.Mockito.never()).append(any());
    }

    @Test
    void requiresSourceService() {
        assertThrows(IllegalArgumentException.class, () -> new OutboxAuditEventRecorder(
                outboxWriter, idGenerator, objectMapper, clock, " "));
    }
}
