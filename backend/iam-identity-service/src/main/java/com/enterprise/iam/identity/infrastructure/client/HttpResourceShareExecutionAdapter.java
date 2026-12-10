package com.enterprise.iam.identity.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.identity.application.port.out.ResourceShareExecutionPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * HTTP client adapter invoking {@code iam-sharing-service} internal approval share grant endpoint
 * instead of cross-database SQL writes to {@code iam_share_acl} (DEF-004).
 */
public final class HttpResourceShareExecutionAdapter implements ResourceShareExecutionPort {

    private static final Logger log = LoggerFactory.getLogger(HttpResourceShareExecutionAdapter.class);

    private final RestClient restClient;

    public HttpResourceShareExecutionAdapter(String sharingBaseUrl) {
        this.restClient = InternalRestClientFactory.create(sharingBaseUrl);
    }

    @Override
    public void grantResourceShare(long tenantId, long userId, long resourceId, int durationHours) {
        try {
            restClient.post()
                    .uri("/internal/v1/shares/grant-approval")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "tenantId", tenantId,
                            "userId", userId,
                            "resourceId", resourceId,
                            "durationHours", durationHours <= 0 ? 168 : durationHours))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Failed to grant resource share via iam-sharing-service: tenantId={}, userId={}, resourceId={}",
                    tenantId, userId, resourceId, ex);
            throw new IllegalStateException("IAM_SHARING_SERVICE_UNAVAILABLE: unable to grant resource share", ex);
        }
    }
}
