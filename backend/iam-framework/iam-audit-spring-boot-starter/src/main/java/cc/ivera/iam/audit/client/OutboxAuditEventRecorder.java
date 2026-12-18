package cc.ivera.iam.audit.client;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.outbox.OutboxWriter;
import cc.ivera.iam.outbox.model.OutboxEventToAppend;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Appends unified audit events to {@code sys_outbox_event} inside the active
 * business write transaction (spec §14.2.7). The relay handler republishes the
 * envelope to the domain exchange with routing key {@value #ROUTING_KEY}.
 */
public final class OutboxAuditEventRecorder implements AuditEventRecorder {

    public static final String EVENT_TYPE = "iam.audit.event";
    public static final String ROUTING_KEY = "iam.audit.event";
    public static final String AGGREGATE_TYPE = "AUDIT_EVENT";
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_DETAIL_JSON_LENGTH = 8192;

    private final OutboxWriter outboxWriter;
    private final PositiveIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String sourceService;

    public OutboxAuditEventRecorder(
            OutboxWriter outboxWriter,
            PositiveIdGenerator idGenerator,
            ObjectMapper objectMapper,
            Clock clock,
            String sourceService) {
        this.outboxWriter = Objects.requireNonNull(outboxWriter, "outboxWriter must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (sourceService == null || sourceService.isBlank()) {
            throw new IllegalArgumentException("sourceService must not be blank");
        }
        this.sourceService = sourceService;
    }

    @Override
    public void record(AuditEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        Instant occurredAt = event.occurredAt() == null ? Instant.now(clock) : event.occurredAt();
        String traceId = event.traceId() != null ? event.traceId() : currentMdcTraceId();
        String payload = encodePayload(event, occurredAt, traceId);
        long eventId = idGenerator.nextId();
        outboxWriter.append(new OutboxEventToAppend(
                eventId,
                eventId,
                event.tenantId(),
                AGGREGATE_TYPE,
                eventId,
                1,
                EVENT_TYPE,
                SCHEMA_VERSION,
                payload,
                occurredAt));
    }

    private String encodePayload(AuditEvent event, Instant occurredAt, String traceId) {
        Map<String, Object> enrichedDetail = enrichDetailWithForensicContext(event.detail());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantId", event.tenantId());
        payload.put("actorId", event.actorId());
        payload.put("action", event.action());
        payload.put("resourceType", event.resourceType());
        payload.put("resourceId", event.resourceId());
        payload.put("detail", enrichedDetail);
        payload.put("traceId", traceId);
        payload.put("occurredAt", occurredAt.toString());
        payload.put("sourceService", sourceService);
        String detailJson = encodeDetail(enrichedDetail);
        if (detailJson.length() > MAX_DETAIL_JSON_LENGTH) {
            throw new IllegalArgumentException(
                    "detail JSON exceeds " + MAX_DETAIL_JSON_LENGTH + " characters");
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("audit event payload is not serializable", e);
        }
    }

    /** DEF-195: Automatically attach forensic clientIp and userAgent from request MDC when available. */
    private static Map<String, Object> enrichDetailWithForensicContext(Map<String, Object> original) {
        String clientIp = MDC.get(TraceContextConstants.MDC_CLIENT_IP);
        String userAgent = MDC.get(TraceContextConstants.MDC_USER_AGENT);
        boolean hasIp = clientIp != null && !clientIp.isBlank();
        boolean hasUa = userAgent != null && !userAgent.isBlank();
        if (!hasIp && !hasUa) {
            return original;
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        if (original != null) {
            merged.putAll(original);
        }
        if (hasIp && !merged.containsKey("clientIp")) {
            merged.put("clientIp", clientIp);
        }
        if (hasUa && !merged.containsKey("userAgent")) {
            merged.put("userAgent", userAgent);
        }
        return merged;
    }

    private String encodeDetail(Map<String, Object> detail) {
        if (detail == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(detail);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("audit event detail is not serializable", e);
        }
    }

    private static String currentMdcTraceId() {
        String traceId = MDC.get(TraceContextConstants.MDC_TRACE_ID);
        if (traceId == null || traceId.isBlank()) {
            return null;
        }
        return traceId;
    }
}
