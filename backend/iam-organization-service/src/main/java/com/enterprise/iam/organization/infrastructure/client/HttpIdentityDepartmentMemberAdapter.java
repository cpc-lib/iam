package com.enterprise.iam.organization.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import com.enterprise.iam.organization.application.port.out.PositionRepository;
import com.enterprise.iam.organization.domain.model.DepartmentMember;
import com.enterprise.iam.organization.domain.model.Position;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * HTTP client adapter querying {@code iam-identity-service} internal department member endpoints
 * and enriching position names from {@code iam_organization}'s own {@link PositionRepository} (DEF-004).
 */
public final class HttpIdentityDepartmentMemberAdapter implements DepartmentMemberDirectoryPort {

    private static final Logger log = LoggerFactory.getLogger(HttpIdentityDepartmentMemberAdapter.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final PositionRepository positionRepository;

    public HttpIdentityDepartmentMemberAdapter(
            String identityBaseUrl,
            ObjectMapper objectMapper,
            PositionRepository positionRepository) {
        this.restClient = InternalRestClientFactory.create(identityBaseUrl);
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.positionRepository = positionRepository;
    }

    @Override
    public List<DepartmentMember> findMembers(long tenantId, long departmentId) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/identity/departments/{departmentId}/members?tenantId={tenantId}",
                            departmentId, tenantId)
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(raw).path("data");
            if (!data.isArray()) {
                return List.of();
            }
            Map<Long, String> positionNames = loadPositionNames(tenantId);
            List<DepartmentMember> members = new ArrayList<>();
            for (JsonNode item : data) {
                Long posId = parseNullableLong(item.path("positionId").asText(null));
                Instant joinedAt = item.hasNonNull("joinedAt") && !item.path("joinedAt").asText().isBlank()
                        ? Instant.parse(item.path("joinedAt").asText())
                        : null;
                members.add(new DepartmentMember(
                        Long.parseUnsignedLong(item.path("userId").asText()),
                        tenantId,
                        item.path("username").asText(""),
                        item.path("displayName").asText(""),
                        item.path("email").asText(null),
                        item.path("phone").asText(null),
                        item.path("status").asText("ACTIVE"),
                        departmentId,
                        posId,
                        posId == null ? null : positionNames.get(posId),
                        joinedAt));
            }
            return members;
        } catch (Exception ex) {
            log.warn("Failed to query department members from iam-identity-service: tenantId={}, departmentId={}",
                    tenantId, departmentId, ex);
            return List.of();
        }
    }

    @Override
    public int countMembers(long tenantId, long departmentId) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/identity/departments/{departmentId}/members/count?tenantId={tenantId}",
                            departmentId, tenantId)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readTree(raw).path("data").asInt(0);
        } catch (Exception ex) {
            log.warn("Failed to count department members from iam-identity-service: tenantId={}, departmentId={}",
                    tenantId, departmentId, ex);
            return 0;
        }
    }

    private Map<Long, String> loadPositionNames(long tenantId) {
        Map<Long, String> map = new HashMap<>();
        if (positionRepository != null) {
            for (Position pos : positionRepository.listPositions(tenantId, null, null, null)) {
                map.put(pos.id(), pos.positionName());
            }
        }
        return map;
    }

    private static Long parseNullableLong(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw)) {
            return null;
        }
        return Long.parseUnsignedLong(raw);
    }
}
