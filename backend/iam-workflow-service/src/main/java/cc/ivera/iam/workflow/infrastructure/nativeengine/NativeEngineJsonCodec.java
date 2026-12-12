package cc.ivera.iam.workflow.infrastructure.nativeengine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * JSON and numeric coercions shared by the native approval engine collaborators. All methods are
 * fail-safe: malformed JSON degrades to empty structures instead of throwing.
 */
final class NativeEngineJsonCodec {

    private final ObjectMapper objectMapper;

    NativeEngineJsonCodec(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }

    Map<String, Object> parseVariables(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception ex) {
            return new LinkedHashMap<>();
        }
    }

    Set<String> parseFlowSet(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashSet<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashSet<String>>() {});
        } catch (Exception ex) {
            return new LinkedHashSet<>();
        }
    }

    static long toLong(Object val, long fallback) {
        if (val instanceof Number n) {
            return n.longValue();
        }
        if (val instanceof String s && !s.isBlank()) {
            try {
                return Long.parseUnsignedLong(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static Long toNullableLong(Object val) {
        if (val == null) {
            return null;
        }
        long v = toLong(val, -1L);
        return v > 0 ? v : null;
    }
}
