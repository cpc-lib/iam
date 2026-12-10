package com.enterprise.iam.workflow.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class HttpIdentityDirectoryAdapter implements IdentityDirectoryClientPort {

    private static final Logger log = LoggerFactory.getLogger(HttpIdentityDirectoryAdapter.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public HttpIdentityDirectoryAdapter(String baseUrl, ObjectMapper objectMapper) {
        this.restClient = InternalRestClientFactory.create(baseUrl);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Override
    public List<DirectoryUser> resolveActiveUsers(long tenantId, List<Long> userIds, List<Long> roleIds, List<Long> positionIds) {
        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromPath("/internal/v1/identity/assignee-directory")
                .queryParam("tenantId", tenantId);
        if (userIds != null && !userIds.isEmpty()) {
            uriBuilder.queryParam("userIds", userIds.toArray());
        }
        if (roleIds != null && !roleIds.isEmpty()) {
            uriBuilder.queryParam("roleIds", roleIds.toArray());
        }
        if (positionIds != null && !positionIds.isEmpty()) {
            uriBuilder.queryParam("positionIds", positionIds.toArray());
        }
        try {
            String raw = restClient.get()
                    .uri(uriBuilder.build().toUriString())
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(raw).path("data");
            List<DirectoryUser> result = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode item : data) {
                    result.add(parseUser(item));
                }
            }
            return result;
        } catch (Exception ex) {
            log.warn("Identity directory lookup failed (Fail-Closed empty result): tenantId={}, userIds={}, roleIds={}, positionIds={}",
                    tenantId, userIds, roleIds, positionIds, ex);
            return List.of();
        }
    }

    @Override
    public Optional<DirectoryUser> findUser(long tenantId, long userId) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/identity/users/{userId}?tenantId={tenantId}", userId, tenantId)
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(raw).path("data");
            if (data.isMissingNode() || data.isNull()) {
                return Optional.empty();
            }
            return Optional.of(parseUser(data));
        } catch (Exception ex) {
            log.warn("Identity user lookup failed: tenantId={}, userId={}", tenantId, userId, ex);
            return Optional.empty();
        }
    }

    @Override
    public void deliverWorkflowCallback(
            long tenantId,
            long requestId,
            String idempotencyKey,
            String status,
            Long approverUserId,
            String comment) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId);
        body.put("status", status);
        if (approverUserId != null) {
            body.put("approverUserId", approverUserId);
        }
        if (comment != null) {
            body.put("comment", comment);
        }
        restClient.post()
                .uri("/internal/v1/approvals/{requestId}/workflow-callback", requestId)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    private static DirectoryUser parseUser(JsonNode item) {
        long userId = Long.parseUnsignedLong(item.path("userId").asText());
        String deptStr = item.path("departmentId").asText(null);
        String posStr = item.path("positionId").asText(null);
        return new DirectoryUser(
                userId,
                item.path("username").asText(""),
                item.path("displayName").asText(""),
                (deptStr == null || deptStr.isBlank()) ? null : Long.parseUnsignedLong(deptStr),
                (posStr == null || posStr.isBlank()) ? null : Long.parseUnsignedLong(posStr),
                item.path("status").asText("ACTIVE"));
    }
}
