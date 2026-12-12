package cc.ivera.iam.common.core.datascope;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Resolves a {@link DataScopeMetadata} from the {@code dataScopes} array in
 * authorization-check obligations. Unknown scope types are preserved (the
 * enforcer fails closed on them); a missing array yields empty metadata,
 * which denies all rows.
 */
public final class ObligationDataScopeResolver {

    private static final List<String> KNOWN_SCOPE_TYPES = List.of(
            "ALL", "SELF", "TEAM", "TEAM_AND_CHILDREN",
            "SPECIFIED_TEAM", "SHARED", "CUSTOM_POLICY");

    private ObligationDataScopeResolver() {
    }

    @SuppressWarnings("unchecked")
    public static DataScopeMetadata fromObligations(
            String resourceType, Map<String, Object> obligations) {
        Objects.requireNonNull(resourceType, "resourceType must not be null");
        Objects.requireNonNull(obligations, "obligations must not be null");
        Object raw = obligations.get("dataScopes");
        if (!(raw instanceof List<?> list)) {
            return new DataScopeMetadata(resourceType, List.of());
        }
        List<DataScopeObligation> scopes = new ArrayList<>();
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> entry)) {
                continue;
            }
            Map<String, Object> map = (Map<String, Object>) entry;
            Object scopeType = map.get("scopeType");
            Object mergeMode = map.get("mergeMode");
            // Fail-Closed (DEF-108): preserve unknown scopeType/mergeMode as a non-matching INTERSECT
            // sentinel so an unrecognized constraint can never be silently dropped to fail open.
            String resolvedScopeType = (scopeType instanceof String s && KNOWN_SCOPE_TYPES.contains(s))
                    ? s
                    : "UNKNOWN_DENY";
            String resolvedMergeMode = (mergeMode instanceof String m && ("UNION".equals(m) || "INTERSECT".equals(m)))
                    ? m
                    : "INTERSECT";
            Object scopeCode = map.get("scopeCode");
            Object customPolicyId = map.get("customPolicyId");
            scopes.add(new DataScopeObligation(
                    resolvedScopeType,
                    scopeCode instanceof String code ? code : null,
                    parseLong(customPolicyId),
                    resolvedMergeMode,
                    parseTeamIds(map.get("teamIds"))));
        }
        return new DataScopeMetadata(resourceType, scopes);
    }

    private static Long parseLong(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static List<Long> parseTeamIds(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Long> teamIds = new ArrayList<>();
        for (Object element : list) {
            Long parsed = parseLong(element);
            if (parsed != null) {
                teamIds.add(parsed);
            }
        }
        return teamIds;
    }
}
