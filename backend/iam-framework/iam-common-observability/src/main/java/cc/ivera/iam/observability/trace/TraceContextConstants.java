package cc.ivera.iam.observability.trace;

import org.slf4j.MDC;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared W3C Trace Context and SLF4J MDC correlation constants and parsers.
 * Strictly sanitizes inbound header values to prevent CRLF log injection.
 */
public final class TraceContextConstants {

    public static final String HEADER_TRACE_ID = "X-Trace-Id";
    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_TRACEPARENT = "traceparent";
    public static final String HEADER_TENANT_ID = "X-Tenant-Id";
    public static final String HEADER_USER_ID = "X-User-Id";

    public static final String MDC_TRACE_ID = "traceId";
    public static final String MDC_SPAN_ID = "spanId";
    public static final String MDC_TRACEPARENT = "traceparent";
    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_TENANT_ID = "tenantId";
    public static final String MDC_USER_ID = "userId";
    public static final String MDC_CLIENT_IP = "clientIp";
    public static final String MDC_USER_AGENT = "userAgent";

    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{4,128}$");
    private static final Pattern NUMERIC_ID_PATTERN = Pattern.compile("^[0-9]{1,20}$");
    private static final Pattern TRACEPARENT_PATTERN =
            Pattern.compile("^00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$");
    private static final Pattern HEX_32_PATTERN = Pattern.compile("^[0-9a-f]{32}$");
    private static final String ZERO_TRACE_ID = "00000000000000000000000000000000";
    private static final String ZERO_SPAN_ID = "0000000000000000";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    private TraceContextConstants() {
    }

    public record ParsedTraceContext(String traceId, String spanId, String traceparent, String requestId) {
    }

    public static ParsedTraceContext resolve(
            String inboundTraceparent,
            String inboundTraceId,
            String inboundRequestId) {
        String traceId = null;
        String flags = "01";

        if (inboundTraceparent != null && !inboundTraceparent.isBlank()) {
            Matcher m = TRACEPARENT_PATTERN.matcher(inboundTraceparent.trim().toLowerCase(Locale.ROOT));
            if (m.matches()
                    && !ZERO_TRACE_ID.equals(m.group(1))
                    && !ZERO_SPAN_ID.equals(m.group(2))) {
                traceId = m.group(1);
                flags = m.group(3);
            }
        }

        if (traceId == null) {
            String safeInbound = sanitizeId(inboundTraceId);
            if (safeInbound != null) {
                traceId = safeInbound;
            } else {
                traceId = generateTraceIdHex32();
            }
        }

        String spanId = generateSpanIdHex16();
        String w3cTraceId = toHex32(traceId);
        String traceparent = "00-" + w3cTraceId + "-" + spanId + "-" + flags;

        String requestId = sanitizeId(inboundRequestId);
        if (requestId == null) {
            requestId = traceId;
        }
        return new ParsedTraceContext(traceId, spanId, traceparent, requestId);
    }

    public static String sanitizeId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return SAFE_ID_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    public static String sanitizeNumericId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return NUMERIC_ID_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    public static String generateTraceIdHex32() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        String hex = HEX.formatHex(bytes);
        return ZERO_TRACE_ID.equals(hex) ? "00000000000000000000000000000001" : hex;
    }

    public static String generateSpanIdHex16() {
        byte[] bytes = new byte[8];
        RANDOM.nextBytes(bytes);
        String hex = HEX.formatHex(bytes);
        return ZERO_SPAN_ID.equals(hex) ? "0000000000000001" : hex;
    }

    /**
     * Returns the sanitized current request {@code traceId} from SLF4J MDC when available,
     * falling back to a freshly generated 32-hex W3C trace ID so JSON {@code traceId},
     * response headers, and structured logs always stay correlated.
     */
    public static String currentTraceId() {
        String mdcTraceId = sanitizeId(MDC.get(MDC_TRACE_ID));
        return mdcTraceId != null ? mdcTraceId : generateTraceIdHex32();
    }

    private static String toHex32(String candidate) {
        String normalized = candidate.replace("-", "").toLowerCase(Locale.ROOT);
        if (HEX_32_PATTERN.matcher(normalized).matches() && !ZERO_TRACE_ID.equals(normalized)) {
            return normalized;
        }
        return generateTraceIdHex32();
    }
}
