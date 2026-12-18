package cc.ivera.iam.organization.infrastructure.client;

import cc.ivera.iam.common.web.client.InternalRestClientFactory;
import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.organization.domain.model.DepartmentMember;
import cc.ivera.iam.organization.domain.model.Position;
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
        return findMembers(tenantId, departmentId, true);
    }

    @Override
    public List<DepartmentMember> findMembers(long tenantId, long departmentId, boolean includeSecondary) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/identity/departments/{departmentId}/members?tenantId={tenantId}&includeSecondary={includeSecondary}",
                            departmentId, tenantId, includeSecondary)
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(raw).path("data");
            if (!data.isArray()) {
                return List.of();
            }
            Map<Long, String> positionNames = loadPositionNames(tenantId);
            List<DepartmentMember> members = new ArrayList<>();
            for (JsonNode item : data) {
                Long assignmentId = parseNullableLong(item.path("assignmentId").asText(null));
                Long posId = parseNullableLong(item.path("positionId").asText(null));
                Instant effectiveFrom = parseNullableInstant(item.path("effectiveFrom"));
                Instant effectiveTo = parseNullableInstant(item.path("effectiveTo"));
                Instant joinedAt = parseNullableInstant(item.path("joinedAt"));
                if (joinedAt == null) {
                    joinedAt = effectiveFrom;
                }
                String assignmentType = item.path("assignmentType").asText("PRIMARY");
                boolean isPrimary = item.has("isPrimary")
                        ? item.path("isPrimary").asBoolean(true)
                        : "PRIMARY".equalsIgnoreCase(assignmentType);
                members.add(new DepartmentMember(
                        assignmentId,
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
                        assignmentType,
                        isPrimary,
                        effectiveFrom,
                        effectiveTo,
                        joinedAt));
            }
            return members;
        } catch (Exception ex) {
            log.warn("Failed to query department members from iam-identity-service: tenantId={}, departmentId={}, includeSecondary={}",
                    tenantId, departmentId, includeSecondary, ex);
            return List.of();
        }
    }

    @Override
    public int countMembers(long tenantId, long departmentId) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/identity/departments/{departmentId}/members/count?tenantId={tenantId}&includeSecondary=true",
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

    @Override
    public int countPositionAssignments(long tenantId, long positionId) {
        try {
            String raw = restClient.get()
                    .uri("/internal/v1/identity/positions/{positionId}/assignments/count?tenantId={tenantId}",
                            positionId, tenantId)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readTree(raw).path("data").asInt(0);
        } catch (Exception ex) {
            log.warn("Failed to count position assignments from iam-identity-service: tenantId={}, positionId={}",
                    tenantId, positionId, ex);
            throw new IllegalStateException("IAM_IDENTITY_SERVICE_UNAVAILABLE: unable to verify position usage", ex);
        }
    }

    private static Instant parseNullableInstant(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String text = node.asText("");
        return text.isBlank() ? null : Instant.parse(text);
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
