package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.UserStatus;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Strict version-1 JSON codec for complete identity and tenant login-projection snapshots. */
public final class LoginProjectionOutboxEventCodec {

    public static final int SCHEMA_VERSION = LoginProjectionOutboxPort.SCHEMA_VERSION;

    private static final String IDENTITY_SCOPE = "IDENTITY";
    private static final String TENANT_SCOPE = "TENANT";
    private static final int MAX_IDENTITY_KEY_BYTES = 64;

    private final ObjectMapper mapper;

    public LoginProjectionOutboxEventCodec(ObjectMapper applicationMapper) {
        Objects.requireNonNull(applicationMapper, "applicationMapper must not be null");
        JsonFactory strictFactory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .build();
        ObjectMapper strictMapper = new ObjectMapper(strictFactory)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        strictMapper.setConfig(strictMapper.getDeserializationConfig()
                .without(MapperFeature.ALLOW_COERCION_OF_SCALARS));
        this.mapper = strictMapper;
    }

    public String encodeIdentity(IdentityProjectionCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return write(IdentityPayload.from(command));
    }

    public IdentityProjectionCommand decodeIdentity(String payload) {
        return decode(payload, IdentityPayload.class).toCommand();
    }

    public String encodeTenant(TenantProjectionCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return write(TenantPayload.from(command));
    }

    public TenantProjectionCommand decodeTenant(String payload) {
        return decode(payload, TenantPayload.class).toCommand();
    }

    /** Decodes either scope into the exact non-null-valued map sent to MQ. */
    public Map<String, Object> decodeToMap(String payload) {
        String scope = readScope(payload);
        if (IDENTITY_SCOPE.equals(scope)) {
            return IdentityPayload.from(decodeIdentity(payload)).toMap();
        }
        if (TENANT_SCOPE.equals(scope)) {
            return TenantPayload.from(decodeTenant(payload)).toMap();
        }
        throw new EventFormatException("login projection event scope is invalid", null);
    }

    public Map<String, Object> toMap(IdentityProjectionCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return IdentityPayload.from(command).toMap();
    }

    public Map<String, Object> toMap(TenantProjectionCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return TenantPayload.from(command).toMap();
    }

    private String readScope(String payload) {
        try {
            JsonNode root = mapper.readValue(payload, JsonNode.class);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("payload must be a JSON object");
            }
            JsonNode scope = root.get("scope");
            if (scope == null || !scope.isTextual() || scope.textValue().isBlank()) {
                throw new IllegalArgumentException("scope must be a non-blank string");
            }
            return scope.textValue();
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new EventFormatException("login projection event payload is invalid", exception);
        }
    }

    private String write(Object payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new EventFormatException("login projection event could not be encoded", exception);
        }
    }

    private <T> T decode(String payload, Class<T> type) {
        try {
            return mapper.readValue(payload, type);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new EventFormatException("login projection event payload is invalid", exception);
        }
    }

    private static long requirePositive(long value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return value;
    }

    private static String requireText(String value, String name, int maximumLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        String normalized = value.trim();
        if (normalized.length() > maximumLength) {
            throw new IllegalArgumentException(name + " exceeds " + maximumLength + " characters");
        }
        return normalized;
    }

    private static <E extends Enum<E>> String requireEnum(
            String value, String name, Class<E> enumType) {
        String normalized = requireText(value, name, 32);
        try {
            return Enum.valueOf(enumType, normalized).name();
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(name + " is invalid", exception);
        }
    }

    private static String requireIdentityStatus(String value) {
        String normalized = requireText(value, "identityStatus", 32);
        if (!"ACTIVE".equals(normalized) && !"DISABLED".equals(normalized)) {
            throw new IllegalArgumentException("identityStatus is invalid");
        }
        return normalized;
    }

    private static String encodeIdentityKey(String identityKey) {
        if (identityKey == null || identityKey.isBlank()) {
            throw new IllegalArgumentException("identityKey must not be blank");
        }
        byte[] bytes = identityKey.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_IDENTITY_KEY_BYTES) {
            throw new IllegalArgumentException("identityKey exceeds 64 UTF-8 bytes");
        }
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static String decodeIdentityKey(String encoded) {
        String normalized = requireText(encoded, "identityKey", 88);
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("identityKey must be valid Base64", exception);
        }
        if (bytes.length == 0 || bytes.length > MAX_IDENTITY_KEY_BYTES) {
            throw new IllegalArgumentException("identityKey must contain 1 to 64 UTF-8 bytes");
        }
        String decoded = new String(bytes, StandardCharsets.UTF_8);
        if (decoded.isBlank()) {
            throw new IllegalArgumentException("identityKey must not be blank");
        }
        return decoded;
    }

    /** Invalid payloads are poison events and must not be retried by the relay. */
    public static final class EventFormatException extends RuntimeException {

        public EventFormatException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private record IdentityPayload(
            String scope,
            long identityId,
            long tenantId,
            long userId,
            String tenantCode,
            String identityType,
            String identityKey,
            String userStatus,
            String tenantStatus,
            String identityStatus,
            boolean deleted) {

        static IdentityPayload from(IdentityProjectionCommand command) {
            return new IdentityPayload(
                    IDENTITY_SCOPE,
                    requirePositive(command.identityId(), "identityId"),
                    requirePositive(command.tenantId(), "tenantId"),
                    requirePositive(command.userId(), "userId"),
                    requireText(command.tenantCode(), "tenantCode", 64),
                    requireEnum(command.identityType(), "identityType", IdentityType.class),
                    encodeIdentityKey(command.identityKey()),
                    requireEnum(command.userStatus(), "userStatus", UserStatus.class),
                    requireEnum(command.tenantStatus(), "tenantStatus", TenantStatus.class),
                    requireIdentityStatus(command.identityStatus()),
                    command.deleted());
        }

        IdentityProjectionCommand toCommand() {
            if (!IDENTITY_SCOPE.equals(scope)) {
                throw new IllegalArgumentException("identity event scope must be IDENTITY");
            }
            return new IdentityProjectionCommand(
                    requirePositive(identityId, "identityId"),
                    requirePositive(tenantId, "tenantId"),
                    requirePositive(userId, "userId"),
                    requireText(tenantCode, "tenantCode", 64),
                    requireEnum(identityType, "identityType", IdentityType.class),
                    decodeIdentityKey(identityKey),
                    requireEnum(userStatus, "userStatus", UserStatus.class),
                    requireEnum(tenantStatus, "tenantStatus", TenantStatus.class),
                    requireIdentityStatus(identityStatus),
                    deleted);
        }

        Map<String, Object> toMap() {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("scope", scope);
            payload.put("identityId", identityId);
            payload.put("tenantId", tenantId);
            payload.put("userId", userId);
            payload.put("tenantCode", tenantCode);
            payload.put("identityType", identityType);
            payload.put("identityKey", identityKey);
            payload.put("userStatus", userStatus);
            payload.put("tenantStatus", tenantStatus);
            payload.put("identityStatus", identityStatus);
            payload.put("deleted", deleted);
            return payload;
        }
    }

    private record TenantPayload(
            String scope,
            long tenantId,
            String tenantCode,
            String tenantStatus) {

        static TenantPayload from(TenantProjectionCommand command) {
            return new TenantPayload(
                    TENANT_SCOPE,
                    requirePositive(command.tenantId(), "tenantId"),
                    requireText(command.tenantCode(), "tenantCode", 64),
                    requireEnum(command.tenantStatus(), "tenantStatus", TenantStatus.class));
        }

        TenantProjectionCommand toCommand() {
            if (!TENANT_SCOPE.equals(scope)) {
                throw new IllegalArgumentException("tenant event scope must be TENANT");
            }
            return new TenantProjectionCommand(
                    requirePositive(tenantId, "tenantId"),
                    requireText(tenantCode, "tenantCode", 64),
                    requireEnum(tenantStatus, "tenantStatus", TenantStatus.class));
        }

        Map<String, Object> toMap() {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("scope", scope);
            payload.put("tenantId", tenantId);
            payload.put("tenantCode", tenantCode);
            payload.put("tenantStatus", tenantStatus);
            return payload;
        }
    }
}
