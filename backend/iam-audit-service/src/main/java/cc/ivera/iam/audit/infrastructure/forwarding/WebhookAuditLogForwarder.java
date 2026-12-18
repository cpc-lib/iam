package cc.ivera.iam.audit.infrastructure.forwarding;

import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.domain.model.ForwardedAuditLog;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * SIEM webhook forwarder ({@code iam.audit.forwarding.mode=webhook}): POSTs the
 * persisted row as JSON to the configured URL. Failures surface as runtime
 * exceptions; callers swallow them so egress never endangers the ledger.
 */
public final class WebhookAuditLogForwarder implements AuditLogForwarder {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final String url;
    private final RestClient restClient;

    public WebhookAuditLogForwarder(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("iam.audit.forwarding.webhook.url must not be blank");
        }
        this.url = url.trim();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(TIMEOUT);
        requestFactory.setReadTimeout(TIMEOUT);
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public void forward(ForwardedAuditLog record) {
        Objects.requireNonNull(record, "record must not be null");
        restClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .body(toJsonBody(record))
                .retrieve()
                .toBodilessEntity();
    }

    private static Map<String, Object> toJsonBody(ForwardedAuditLog record) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", record.id());
        body.put("tenantId", record.tenantId());
        body.put("actorId", record.actorId());
        body.put("action", record.action());
        body.put("resourceType", record.resourceType());
        body.put("resourceId", record.resourceId());
        body.put("detail", record.detail());
        body.put("traceId", record.traceId());
        body.put("createdAt", record.createdAt().toString());
        body.put("digest", record.digest());
        return body;
    }
}
