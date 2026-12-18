package cc.ivera.iam.authorization.interfaces.http.dto;

import cc.ivera.iam.authorization.domain.model.AuthorizationDecision;
import cc.ivera.iam.authorization.domain.model.AuthorizationResult;
import cc.ivera.iam.common.web.json.NumericLong;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Online policy simulation response (DEF-181 / SPEC §6.5).
 * 64-bit identifiers are serialized as decimal strings.
 */
public record SimulateAuthorizationResponse(
        String decisionId,
        String decision,
        String reasonCode,
        @NumericLong long permissionVersion,
        List<String> matchedGrantIds,
        Map<String, Object> obligations,
        Instant evaluatedAt,
        List<String> sanitizedSteps) {

    public static SimulateAuthorizationResponse fromResult(
            AuthorizationResult result,
            String resourceCode,
            String operationCode) {
        List<String> steps = new ArrayList<>();
        steps.add("target=" + resourceCode + ":" + operationCode);
        steps.add("permission_version=" + result.permissionVersion());
        steps.add("decision=" + result.decision().name() + " (" + result.reasonCode() + ")");
        if (result.decision() == AuthorizationDecision.ALLOW) {
            steps.add("matched_grant_ids=" + result.matchedGrantIds());
        }
        if (result.obligations() != null && !result.obligations().isEmpty()) {
            result.obligations().forEach((key, value) -> {
                if (value instanceof List<?> list) {
                    steps.add("obligation." + key + ".count=" + list.size());
                } else if (value instanceof Map<?, ?> map) {
                    steps.add("obligation." + key + ".keys=" + map.size());
                } else {
                    steps.add("obligation." + key + "=present");
                }
            });
        }
        return new SimulateAuthorizationResponse(
                String.valueOf(result.decisionId()),
                result.decision().name(),
                result.reasonCode(),
                result.permissionVersion(),
                result.matchedGrantIds().stream().map(String::valueOf).toList(),
                result.obligations(),
                result.evaluatedAt(),
                List.copyOf(steps));
    }
}
