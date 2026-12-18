package cc.ivera.iam.observability.trace;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Servlet filter that establishes sanitized W3C traceparent / X-Trace-Id / tenantId / userId
 * in SLF4J MDC for structured log correlation and downstream propagation, and always clears
 * MDC on exit to prevent thread-pool leakage.
 */
public final class ServletTraceMdcFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        TraceContextConstants.ParsedTraceContext ctx = TraceContextConstants.resolve(
                request.getHeader(TraceContextConstants.HEADER_TRACEPARENT),
                request.getHeader(TraceContextConstants.HEADER_TRACE_ID),
                request.getHeader(TraceContextConstants.HEADER_REQUEST_ID));

        String tenantId = TraceContextConstants.sanitizeNumericId(
                request.getHeader(TraceContextConstants.HEADER_TENANT_ID));
        String userId = TraceContextConstants.sanitizeNumericId(
                request.getHeader(TraceContextConstants.HEADER_USER_ID));
        String clientIp = sanitizeHeaderValue(resolveClientIp(request), 64);
        String userAgent = sanitizeHeaderValue(request.getHeader("User-Agent"), 256);

        try {
            MDC.put(TraceContextConstants.MDC_TRACE_ID, ctx.traceId());
            MDC.put(TraceContextConstants.MDC_SPAN_ID, ctx.spanId());
            MDC.put(TraceContextConstants.MDC_TRACEPARENT, ctx.traceparent());
            MDC.put(TraceContextConstants.MDC_REQUEST_ID, ctx.requestId());
            if (tenantId != null) {
                MDC.put(TraceContextConstants.MDC_TENANT_ID, tenantId);
            }
            if (userId != null) {
                MDC.put(TraceContextConstants.MDC_USER_ID, userId);
            }
            if (clientIp != null) {
                MDC.put(TraceContextConstants.MDC_CLIENT_IP, clientIp);
            }
            if (userAgent != null) {
                MDC.put(TraceContextConstants.MDC_USER_AGENT, userAgent);
            }

            response.setHeader(TraceContextConstants.HEADER_TRACE_ID, ctx.traceId());
            response.setHeader(TraceContextConstants.HEADER_TRACEPARENT, ctx.traceparent());

            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(TraceContextConstants.MDC_TRACE_ID);
            MDC.remove(TraceContextConstants.MDC_SPAN_ID);
            MDC.remove(TraceContextConstants.MDC_TRACEPARENT);
            MDC.remove(TraceContextConstants.MDC_REQUEST_ID);
            MDC.remove(TraceContextConstants.MDC_TENANT_ID);
            MDC.remove(TraceContextConstants.MDC_USER_ID);
            MDC.remove(TraceContextConstants.MDC_CLIENT_IP);
            MDC.remove(TraceContextConstants.MDC_USER_AGENT);
        }
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }

    private static String sanitizeHeaderValue(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }
}
