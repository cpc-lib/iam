package cc.ivera.iam.identity.infrastructure.client;

import cc.ivera.iam.common.web.client.InternalRestClientFactory;
import cc.ivera.iam.identity.application.port.out.OrganizationTargetValidationPort;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * HTTP client adapter validating assignment department/position targets against
 * {@code iam-organization-service} (SPEC §2.2 invariant #4, Fail-Closed).
 */
public final class HttpOrganizationTargetValidationAdapter implements OrganizationTargetValidationPort {

    private static final Logger log = LoggerFactory.getLogger(HttpOrganizationTargetValidationAdapter.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public HttpOrganizationTargetValidationAdapter(String organizationBaseUrl, ObjectMapper objectMapper) {
        this.restClient = InternalRestClientFactory.create(organizationBaseUrl);
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public void validateTargets(long tenantId, Set<Long> departmentIds, Set<Long> positionIds) {
        List<Long> deptList = departmentIds == null ? List.of() : departmentIds.stream().sorted().toList();
        List<Long> posList = positionIds == null ? List.of() : positionIds.stream().sorted().toList();
        if (deptList.isEmpty() && posList.isEmpty()) {
            return;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("departmentIds", deptList);
            body.put("positionIds", posList);

            String raw = restClient.post()
                    .uri("/internal/v1/organizations/assignments/validate-targets")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(raw);
            if (!root.path("success").asBoolean(false)) {
                throw UserAssignmentException.unprocessable(
                        UserAssignmentException.CODE_TARGET_INVALID,
                        root.path("message").asText("invalid department or position assignment target"));
            }
            JsonNode data = root.path("data");
            if (!data.path("valid").asBoolean(false)) {
                String reason = data.path("reason").asText("department or position does not exist or is inactive");
                throw UserAssignmentException.unprocessable(
                        UserAssignmentException.CODE_TARGET_INVALID,
                        reason);
            }
        } catch (UserAssignmentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to validate assignment targets with iam-organization-service: tenantId={}, deptIds={}, posIds={}",
                    tenantId, deptList, posList, ex);
            throw UserAssignmentException.serviceUnavailable(
                    UserAssignmentException.CODE_ORG_SERVICE_UNAVAILABLE,
                    "unable to validate assignment targets against iam-organization-service",
                    ex);
        }
    }
}
