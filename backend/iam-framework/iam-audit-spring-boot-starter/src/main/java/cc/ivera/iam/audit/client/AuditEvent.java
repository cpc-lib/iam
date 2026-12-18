package cc.ivera.iam.audit.client;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Unified audit fact reported by a business service (spec §14.2.7).
 *
 * <p>Instances are immutable and validated eagerly so an invalid audit fact
 * fails the business transaction (Fail-Closed) instead of being silently
 * dropped from the WORM trail. {@code occurredAt} and {@code traceId} may be
 * {@code null}; the recorder stamps {@code occurredAt} from its clock and
 * falls back to the MDC trace id before appending the outbox envelope.
 */
public record AuditEvent(
        long tenantId,
        long actorId,
        String action,
        String resourceType,
        long resourceId,
        Map<String, Object> detail,
        String traceId,
        Instant occurredAt) {

    public static final int MAX_CODE_LENGTH = 128;
    public static final int MAX_TRACE_ID_LENGTH = 64;

    private static final Pattern CODE = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,127}$");

    public AuditEvent {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (actorId <= 0) {
            throw new IllegalArgumentException("actorId must be positive");
        }
        action = requireCode(action, "action");
        resourceType = requireCode(resourceType, "resourceType");
        if (resourceId <= 0) {
            throw new IllegalArgumentException("resourceId must be positive");
        }
        detail = detail == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(detail));
        if (traceId != null && (traceId.isBlank() || traceId.length() > MAX_TRACE_ID_LENGTH)) {
            throw new IllegalArgumentException(
                    "traceId must be non-blank and at most " + MAX_TRACE_ID_LENGTH + " characters");
        }
    }

    private static String requireCode(String value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        if (!CODE.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    name + " must match ^[A-Za-z][A-Za-z0-9_-]{0,127}$");
        }
        return value;
    }
}
