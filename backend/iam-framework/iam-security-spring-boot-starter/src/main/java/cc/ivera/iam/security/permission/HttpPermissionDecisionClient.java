package cc.ivera.iam.security.permission;

import cc.ivera.iam.common.security.internal.InternalServiceTokenCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Blocking PDP client used by servlet business services. Any transport,
 * authentication or parsing problem resolves to {@link Decision#UNAVAILABLE}
 * so callers can fail closed with 503 instead of allowing the request.
 * Logs structured diagnostics and propagates {@code X-Trace-Id} (DEF-068).
 */
public final class HttpPermissionDecisionClient implements PermissionDecisionClient {

    private static final Logger log = LoggerFactory.getLogger(HttpPermissionDecisionClient.class);

    private final URI decisionUri;
    private final String internalTokenHeader;
    private final InternalServiceTokenCodec internalTokenCodec;
    private final String serviceName;
    private final Duration timeout;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;

    public HttpPermissionDecisionClient(
            String decisionUrl,
            String internalTokenHeader,
            String internalTokenSecret,
            String serviceName,
            Duration timeout) {
        this.decisionUri = URI.create(decisionUrl);
        this.internalTokenHeader = internalTokenHeader;
        this.internalTokenCodec = new InternalServiceTokenCodec(internalTokenSecret);
        this.serviceName = serviceName;
        this.timeout = timeout;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
    }

    @Override
    public Decision decide(PermissionCheckCommand command) {
        long startNanos = System.nanoTime();
        String traceId = resolveTraceId(command.requestId());
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("tenantId", command.tenantId());
            payload.put("subjectId", command.subjectId());
            payload.put("sessionId", command.sessionId());
            payload.put("resourceCode", command.resourceCode());
            payload.put("operationCode", command.operationCode());
            if (command.resourceInstanceId() != null) {
                payload.put("resourceInstanceId", command.resourceInstanceId());
            }
            payload.put("requestId", command.requestId());
            if (command.context() != null && !command.context().isEmpty()) {
                payload.put("context", command.context());
            }

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(decisionUri)
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("X-Trace-Id", traceId);
            String traceparent = MDC.get("traceparent");
            if (traceparent != null && !traceparent.isBlank()) {
                reqBuilder.header("traceparent", traceparent);
            }
            if (internalTokenHeader != null && !internalTokenHeader.isBlank()) {
                reqBuilder.header(internalTokenHeader,
                        internalTokenCodec.issue(serviceName, command.tenantId()));
            }
            HttpRequest request = reqBuilder
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (response.statusCode() != 200) {
                log.warn("PDP authorization check returned non-200 status={}, uri={}, resource={}:{}, traceId={}, elapsedMs={}",
                        response.statusCode(), decisionUri, command.resourceCode(), command.operationCode(), traceId, elapsedMs);
                return Decision.UNAVAILABLE;
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            return "ALLOW".equalsIgnoreCase(data.path("decision").asText(""))
                    ? Decision.ALLOW
                    : Decision.DENY;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.error("PDP authorization check interrupted: uri={}, resource={}:{}, traceId={}",
                    decisionUri, command.resourceCode(), command.operationCode(), traceId, exception);
            return Decision.UNAVAILABLE;
        } catch (IOException | RuntimeException exception) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.error("PDP authorization check failed: uri={}, resource={}:{}, traceId={}, elapsedMs={}, error={}",
                    decisionUri, command.resourceCode(), command.operationCode(), traceId, elapsedMs, exception.getMessage());
            return Decision.UNAVAILABLE;
        }
    }

    private static String resolveTraceId(String requestId) {
        String mdc = MDC.get("traceId");
        if (mdc != null && !mdc.isBlank()) {
            return mdc;
        }
        return requestId != null ? requestId : "trace-unavailable";
    }
}
