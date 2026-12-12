package cc.ivera.iam.job.infrastructure.client;

import cc.ivera.iam.common.web.client.InternalRestClientFactory;
import cc.ivera.iam.job.application.port.out.DownstreamReconciliationClient;
import cc.ivera.iam.job.domain.model.JobExecutionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * HTTP adapter calling real internal reconciliation endpoints across
 * {@code iam-sharing-service}, {@code iam-auth-service}, and {@code iam-file-service} (DEF-079 / DEF-121).
 */
public final class HttpDownstreamReconciliationAdapter implements DownstreamReconciliationClient {

    private static final Logger log = LoggerFactory.getLogger(HttpDownstreamReconciliationAdapter.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration RECONCILE_READ_TIMEOUT = Duration.ofSeconds(60);

    private final RestClient sharingClient;
    private final RestClient authClient;
    private final RestClient fileClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public HttpDownstreamReconciliationAdapter(
            String sharingBaseUrl,
            String authBaseUrl,
            String fileBaseUrl) {
        this.sharingClient = buildClient(sharingBaseUrl);
        this.authClient = buildClient(authBaseUrl);
        this.fileClient = buildClient(fileBaseUrl);
    }

    @Override
    public JobExecutionResult reconcileExpiredShares() {
        return invoke(sharingClient, "iam-sharing-service", "/internal/v1/shares/reconcile-expired");
    }

    @Override
    public JobExecutionResult reconcileOrphanSessions() {
        return invoke(authClient, "iam-auth-service", "/internal/v1/auth/sessions/reconcile-orphans");
    }

    @Override
    public JobExecutionResult reconcileStorageQuotas() {
        return invoke(fileClient, "iam-file-service", "/internal/v1/files/reconcile-quotas");
    }

    private JobExecutionResult invoke(RestClient client, String serviceName, String path) {
        if (client == null) {
            return JobExecutionResult.failure("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED: " + serviceName);
        }
        try {
            String body = client.post()
                    .uri(path)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return JobExecutionResult.success(0, 0);
            }
            JsonNode root = objectMapper.readTree(body);
            if (!root.path("success").asBoolean(false)) {
                String code = root.path("code").asText("DOWNSTREAM_ERROR");
                return JobExecutionResult.failure(serviceName + " returned unsuccessful envelope: " + code);
            }
            JsonNode data = root.path("data");
            int processed = data.path("processed").asInt(0);
            int converged = data.path("converged").asInt(0);
            return JobExecutionResult.success(processed, converged);
        } catch (Exception ex) {
            log.warn("Downstream reconciliation failed: service={}, path={}, error={}",
                    serviceName, path, ex.getMessage());
            return JobExecutionResult.failure(serviceName + " reconciliation failed: " + ex.getClass().getSimpleName());
        }
    }

    private static RestClient buildClient(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return null;
        }
        return InternalRestClientFactory.create(baseUrl.trim(), CONNECT_TIMEOUT, RECONCILE_READ_TIMEOUT, null);
    }
}
