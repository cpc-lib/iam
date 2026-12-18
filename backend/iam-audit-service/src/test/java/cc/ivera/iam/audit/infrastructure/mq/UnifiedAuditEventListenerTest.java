package cc.ivera.iam.audit.infrastructure.mq;

import cc.ivera.iam.audit.application.command.RecordSourcedAuditLogCommand;
import cc.ivera.iam.audit.application.service.RecordSourcedAuditLogUseCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UnifiedAuditEventListenerTest {

    private RecordSourcedAuditLogUseCase useCase;
    private UnifiedAuditEventListener listener;

    @BeforeEach
    void setUp() {
        useCase = mock(RecordSourcedAuditLogUseCase.class);
        listener = new UnifiedAuditEventListener(useCase, new ObjectMapper());
    }

    @Test
    void recordsValidUnifiedAuditEvent() {
        Message message = message("""
                {
                  "tenantId": 7,
                  "actorId": 11,
                  "action": "user.login",
                  "resourceType": "USER",
                  "resourceId": 101,
                  "detail": {"requestId": "req-1"},
                  "traceId": "trace-1",
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);
        when(useCase.record(any())).thenReturn(true);

        listener.onMessage(message);

        ArgumentCaptor<RecordSourcedAuditLogCommand> command =
                ArgumentCaptor.forClass(RecordSourcedAuditLogCommand.class);
        verify(useCase).record(command.capture());
        assertThat(command.getValue()).isEqualTo(new RecordSourcedAuditLogCommand(
                "iam-auth-service",
                9001L,
                7L,
                11L,
                "user.login",
                "USER",
                101L,
                "{\"requestId\":\"req-1\"}",
                "trace-1",
                Instant.parse("2026-10-04T12:30:00Z")));
    }

    @Test
    void treatsAbsentDetailAndTraceIdKeysAsNull() {
        Message message = message("""
                {
                  "tenantId": 7,
                  "actorId": 11,
                  "action": "user.login",
                  "resourceType": "USER",
                  "resourceId": 101,
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);
        when(useCase.record(any())).thenReturn(true);

        listener.onMessage(message);

        ArgumentCaptor<RecordSourcedAuditLogCommand> command =
                ArgumentCaptor.forClass(RecordSourcedAuditLogCommand.class);
        verify(useCase).record(command.capture());
        assertThat(command.getValue().detail()).isNull();
        assertThat(command.getValue().traceId()).isNull();
    }

    @Test
    void acknowledgesDuplicateRedeliveryAfterUseCaseReportsExistingSourceEvent() {
        Message message = message("""
                {
                  "tenantId": 7,
                  "actorId": 11,
                  "action": "user.login",
                  "resourceType": "USER",
                  "resourceId": 101,
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);
        when(useCase.record(any())).thenReturn(true, false);

        assertThatCode(() -> {
            listener.onMessage(message);
            listener.onMessage(message);
        }).doesNotThrowAnyException();

        verify(useCase, times(2)).record(any());
    }

    @Test
    void rejectsPoisonMessageWithoutRequeue() {
        Message message = message("{not-json");

        assertThatThrownBy(() -> listener.onMessage(message))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(useCase, never()).record(any());
    }

    @Test
    void rejectsEnvelopeMissingRequiredHeaders() {
        Message message = message("""
                {
                  "tenantId": 7,
                  "actorId": 11,
                  "action": "user.login",
                  "resourceType": "USER",
                  "resourceId": 101,
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);
        message.getMessageProperties().getHeaders().remove("iam-event-id");

        assertThatThrownBy(() -> listener.onMessage(message))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(useCase, never()).record(any());
    }

    @Test
    void rejectsEnvelopeWhoseTenantDoesNotMatchPayload() {
        Message message = message("""
                {
                  "tenantId": 8,
                  "actorId": 11,
                  "action": "user.login",
                  "resourceType": "USER",
                  "resourceId": 101,
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);

        assertThatThrownBy(() -> listener.onMessage(message))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(useCase, never()).record(any());
    }

    @Test
    void rejectsEnvelopeWithWrongAggregateType() {
        Message message = message("""
                {
                  "tenantId": 7,
                  "actorId": 11,
                  "action": "user.login",
                  "resourceType": "USER",
                  "resourceId": 101,
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);
        message.getMessageProperties().setHeader("iam-aggregate-type", "LOGIN_SESSION");

        assertThatThrownBy(() -> listener.onMessage(message))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(useCase, never()).record(any());
    }

    @Test
    void rejectsEnvelopeMissingRequiredPayloadFields() {
        Message message = message("""
                {
                  "tenantId": 7,
                  "actorId": 11,
                  "resourceType": "USER",
                  "resourceId": 101,
                  "occurredAt": "2026-10-04T12:30:00Z",
                  "sourceService": "iam-auth-service"
                }
                """);

        assertThatThrownBy(() -> listener.onMessage(message))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(useCase, never()).record(any());
    }

    private static Message message(String body) {
        MessageProperties properties = new MessageProperties();
        properties.setReceivedRoutingKey(UnifiedAuditEventListener.ROUTING_KEY);
        properties.setHeader("iam-event-id", 9001L);
        properties.setHeader("iam-event-type", UnifiedAuditEventListener.ROUTING_KEY);
        properties.setHeader("iam-schema-version", 1);
        properties.setHeader("iam-tenant-id", 7L);
        properties.setHeader("iam-aggregate-type", "AUDIT_EVENT");
        return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }
}
