package cc.ivera.iam.auth.infrastructure.mq;

import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.LoginIdentityProjectionRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

/**
 * Maintains the auth-local login identity projection. Malformed events are
 * rejected without requeue; database failures remain retryable.
 */
public final class LoginProjectionEventListener {

    public static final String ROUTING_KEY = "identity.login-projection.changed";

    private static final String INVALID_EVENT = "INVALID_LOGIN_PROJECTION_EVENT";
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };
    private static final Logger log = LoggerFactory.getLogger(LoginProjectionEventListener.class);

    private final AuthPersistenceMapper mapper;
    private final ObjectMapper objectMapper;

    public LoginProjectionEventListener(AuthPersistenceMapper mapper, ObjectMapper objectMapper) {
        this.mapper = Objects.requireNonNull(mapper);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @RabbitListener(queues = "${iam.auth.login-projection.queue:iam.auth.login-projection}")
    public void onMessage(Message message) {
        try {
            Map<String, Object> payload = decode(message);
            String scope = requiredText(payload.get("scope"), "scope", 16);
            switch (scope) {
                case "IDENTITY" -> applyIdentity(payload);
                case "TENANT" -> applyTenant(payload);
                default -> throw new IllegalArgumentException("unsupported scope");
            }
        } catch (IllegalArgumentException | NullPointerException | JsonProcessingException e) {
            log.warn("rejecting invalid login projection event ({})", e.getClass().getSimpleName());
            throw new AmqpRejectAndDontRequeueException(INVALID_EVENT, e);
        }
    }

    private Map<String, Object> decode(Message message) throws JsonProcessingException {
        if (message == null || message.getBody() == null) {
            throw new IllegalArgumentException("message body is required");
        }
        Map<String, Object> payload = objectMapper.readValue(
                new String(message.getBody(), StandardCharsets.UTF_8), MAP_TYPE);
        if (payload == null) {
            throw new IllegalArgumentException("payload must be an object");
        }
        return payload;
    }

    private void applyIdentity(Map<String, Object> payload) {
        long identityId = requiredPositiveLong(payload.get("identityId"), "identityId");
        if (requiredBoolean(payload.get("deleted"), "deleted")) {
            mapper.markLoginIdentityProjectionDeleted(
                    identityId, requiredPositiveLong(payload.get("tenantId"), "tenantId"));
            return;
        }

        mapper.upsertLoginIdentityProjection(new LoginIdentityProjectionRow(
                identityId,
                requiredPositiveLong(payload.get("tenantId"), "tenantId"),
                requiredPositiveLong(payload.get("userId"), "userId"),
                requiredText(payload.get("tenantCode"), "tenantCode", 64),
                requiredText(payload.get("identityType"), "identityType", 32),
                decodeIdentityKey(payload.get("identityKey")),
                requiredText(payload.get("userStatus"), "userStatus", 32),
                requiredText(payload.get("tenantStatus"), "tenantStatus", 32),
                requiredText(payload.get("identityStatus"), "identityStatus", 32)));
    }

    private void applyTenant(Map<String, Object> payload) {
        mapper.updateTenantProjectionStatus(
                requiredPositiveLong(payload.get("tenantId"), "tenantId"),
                requiredText(payload.get("tenantCode"), "tenantCode", 64),
                requiredText(payload.get("tenantStatus"), "tenantStatus", 32));
    }

    private static String decodeIdentityKey(Object value) {
        String encoded = requiredText(value, "identityKey", 128);
        final byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("identityKey must be Base64", e);
        }
        if (bytes.length == 0 || bytes.length > 64) {
            throw new IllegalArgumentException("identityKey must decode to 1..64 bytes");
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("identityKey must contain UTF-8 bytes", e);
        }
    }

    private static String requiredText(Object value, String name, int maximumLength) {
        if (!(value instanceof String text) || text.isBlank() || text.length() > maximumLength) {
            throw new IllegalArgumentException(name + " must be a non-empty bounded string");
        }
        return text;
    }

    private static boolean requiredBoolean(Object value, String name) {
        if (!(value instanceof Boolean bool)) {
            throw new IllegalArgumentException(name + " must be a boolean");
        }
        return bool;
    }

    private static long requiredPositiveLong(Object value, String name) {
        if (value instanceof Number number) {
            long result = number.longValue();
            if (result > 0 && number.doubleValue() == result) {
                return result;
            }
        } else if (value instanceof String text) {
            try {
                long result = Long.parseLong(text.trim());
                if (result > 0) {
                    return result;
                }
            } catch (NumberFormatException ignored) {
                // Report the common validation error below.
            }
        }
        throw new IllegalArgumentException(name + " must be a positive integer");
    }
}
