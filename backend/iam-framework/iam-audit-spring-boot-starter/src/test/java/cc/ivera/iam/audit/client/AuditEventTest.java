package cc.ivera.iam.audit.client;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class AuditEventTest {

    @Test
    void acceptsValidEventAndCopiesDetail() {
        Map<String, Object> detail = new HashMap<>();
        detail.put("roleCode", "AUDITOR");
        AuditEvent event = new AuditEvent(
                2, 3, "CREATE", "ROLE", 4, detail, "trace-1", Instant.parse("2026-12-13T00:00:00Z"));
        assertEquals(2, event.tenantId());
        assertEquals("CREATE", event.action());
        assertEquals("ROLE", event.resourceType());
        assertEquals("trace-1", event.traceId());
        detail.put("injected", "after");
        assertEquals(1, event.detail().size());
    }

    @Test
    void allowsNullDetailTraceIdAndOccurredAt() {
        AuditEvent event = new AuditEvent(2, 3, "DELETE", "USER", 4, null, null, null);
        assertNull(event.detail());
        assertNull(event.traceId());
        assertNull(event.occurredAt());
    }

    @Test
    void rejectsNonPositiveIdentifiers() {
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                0, 3, "CREATE", "ROLE", 4, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, -1, "CREATE", "ROLE", 4, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "CREATE", "ROLE", 0, null, null, null));
    }

    @Test
    void rejectsInvalidCodes() {
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, null, "ROLE", 4, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "", "ROLE", 4, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "9BAD", "ROLE", 4, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "CREATE", "has space", 4, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "A".repeat(129), "ROLE", 4, null, null, null));
    }

    @Test
    void rejectsInvalidTraceId() {
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "CREATE", "ROLE", 4, null, " ", null));
        assertThrows(IllegalArgumentException.class, () -> new AuditEvent(
                2, 3, "CREATE", "ROLE", 4, null, "t".repeat(65), null));
    }
}
