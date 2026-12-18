package cc.ivera.iam.auth.infrastructure.mq;

import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.LoginIdentityProjectionRow;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class LoginProjectionEventListenerTest {

    private AuthPersistenceMapper mapper;
    private LoginProjectionEventListener listener;

    @BeforeEach
    void setUp() {
        mapper = mock(AuthPersistenceMapper.class);
        listener = new LoginProjectionEventListener(mapper, new ObjectMapper());
    }

    @Test
    void upsertsIdentitySnapshotWithDecodedIdentityKey() {
        listener.onMessage(message(identityBody(Base64.getEncoder().encodeToString(
                "alice@example.com".getBytes(StandardCharsets.UTF_8)))));

        verify(mapper).upsertLoginIdentityProjection(new LoginIdentityProjectionRow(
                9001L, 1001L, 2002L, "acme", "EMAIL", "alice@example.com",
                "ACTIVE", "ACTIVE", "ACTIVE"));
    }

    @Test
    void appliesTenantSnapshotToAllProjectionRows() {
        listener.onMessage(message("""
                {"scope":"TENANT","tenantId":1001,"tenantCode":"acme-new","tenantStatus":"SUSPENDED"}
                """));

        verify(mapper).updateTenantProjectionStatus(1001L, "acme-new", "SUSPENDED");
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void logicallyDeletesIdentityFromDeleteEvent() {
        listener.onMessage(message("""
                {"scope":"IDENTITY","identityId":9001,"tenantId":1001,"deleted":true}
                """));

        verify(mapper).markLoginIdentityProjectionDeleted(9001L, 1001L);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void rejectsPoisonMessagesWithoutRequeue() {
        assertThatThrownBy(() -> listener.onMessage(message("{not-json")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> listener.onMessage(message("{}")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> listener.onMessage(message(identityBody("not-base64!"))))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);

        verifyNoInteractions(mapper);
    }

    @Test
    void leavesPersistenceFailuresRetryable() {
        IllegalStateException failure = new IllegalStateException("database unavailable");
        doThrow(failure).when(mapper).updateTenantProjectionStatus(1001L, "acme", "ACTIVE");
        Message event = message("""
                {"scope":"TENANT","tenantId":1001,"tenantCode":"acme","tenantStatus":"ACTIVE"}
                """);

        assertThatThrownBy(() -> listener.onMessage(event)).isSameAs(failure);
    }

    private static String identityBody(String identityKey) {
        return """
                {
                  "scope":"IDENTITY", "identityId":"9001", "tenantId":1001, "userId":2002,
                  "tenantCode":"acme", "identityType":"EMAIL", "identityKey":"%s",
                  "userStatus":"ACTIVE", "tenantStatus":"ACTIVE", "identityStatus":"ACTIVE",
                  "deleted":false
                }
                """.formatted(identityKey);
    }

    private static Message message(String body) {
        return new Message(body.getBytes(StandardCharsets.UTF_8));
    }
}
