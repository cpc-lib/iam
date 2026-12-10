package com.enterprise.iam.workflow.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class HttpOrganizationLeaderAdapter implements OrganizationLeaderClientPort {

    private static final Logger log = LoggerFactory.getLogger(HttpOrganizationLeaderAdapter.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public HttpOrganizationLeaderAdapter(String baseUrl, ObjectMapper objectMapper) {
        this.restClient = InternalRestClientFactory.create(baseUrl);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Override
    public List<LeaderChainNode> getLeaderChain(long tenantId, long departmentId, int maxLevel) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/organizations/leader-chain?tenantId={t}&departmentId={d}&maxLevel={m}",
                            tenantId, departmentId, maxLevel)
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(raw).path("data");
            List<LeaderChainNode> result = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode item : data) {
                    String leaderStr = item.path("leaderUserId").asText(null);
                    result.add(new LeaderChainNode(
                            item.path("level").asInt(),
                            Long.parseUnsignedLong(item.path("departmentId").asText()),
                            item.path("orgCode").asText(""),
                            item.path("orgName").asText(""),
                            (leaderStr == null || leaderStr.isBlank()) ? null : Long.parseUnsignedLong(leaderStr)));
                }
            }
            return result;
        } catch (Exception ex) {
            log.warn("Organization leader-chain lookup failed: tenantId={}, departmentId={}, maxLevel={}",
                    tenantId, departmentId, maxLevel, ex);
            return List.of();
        }
    }

    @Override
    public List<Long> getActiveTeamMembers(long tenantId, long teamId) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/organizations/teams/{teamId}/members?tenantId={t}", teamId, tenantId)
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(raw).path("data");
            List<Long> ids = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode item : data) {
                    ids.add(Long.parseUnsignedLong(item.asText()));
                }
            }
            return ids;
        } catch (Exception ex) {
            log.warn("Organization team members lookup failed: tenantId={}, teamId={}", tenantId, teamId, ex);
            return List.of();
        }
    }
}
