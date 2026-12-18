package cc.ivera.iam.audit.infrastructure.mq;

import cc.ivera.iam.audit.application.command.AppendDeadLetterCommand;
import cc.ivera.iam.audit.application.service.AppendDeadLetterUseCase;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeadLetterArchiveListenerTest {

    private AppendDeadLetterUseCase useCase;
    private DeadLetterArchiveListener listener;

    @BeforeEach
    void setUp() {
        useCase = Mockito.mock(AppendDeadLetterUseCase.class);
        listener = new DeadLetterArchiveListener(useCase, new ObjectMapper());
    }

    @Test
    void archivesDeadLetterWithOriginalRoutingMetadataFromXDeath() throws Exception {
        when(useCase.append(any())).thenReturn(true);

        listener.onDeadLetter(deadLettered("msg-1"));

        ArgumentCaptor<AppendDeadLetterCommand> captor = ArgumentCaptor.forClass(AppendDeadLetterCommand.class);
        verify(useCase).append(captor.capture());
        AppendDeadLetterCommand command = captor.getValue();
        assertThat(command.queueName()).isEqualTo("iam.audit.auth-login.dlq");
        assertThat(command.messageId()).isEqualTo("msg-1");
        assertThat(command.originalQueue()).isEqualTo("iam.audit.auth-login");
        assertThat(command.originalExchange()).isEqualTo("iam.domain.events");
        assertThat(command.routingKey()).isEqualTo("auth.login.succeeded");
        assertThat(command.eventType()).isEqualTo("auth.login.succeeded");
        assertThat(command.tenantId()).isEqualTo(1001L);
        assertThat(command.errorCode()).isEqualTo("rejected");
        assertThat(command.errorMessage()).isEqualTo("listener retries exhausted");
        assertThat(command.payload()).contains("\"tenantId\":1001");

        Map<String, Object> headers = new ObjectMapper()
                .readValue(command.headersJson(), new TypeReference<>() { });
        assertThat(headers).containsKey("iam-event-type").doesNotContainKey("x-death");
    }

    @Test
    void stillArchivesWhenEnvelopeMetadataIsMissing() {
        when(useCase.append(any())).thenReturn(false);

        MessageProperties properties = new MessageProperties();
        properties.setConsumerQueue("iam.authz.share-acl.dlq");
        listener.onDeadLetter(new Message("{}".getBytes(StandardCharsets.UTF_8), properties));

        ArgumentCaptor<AppendDeadLetterCommand> captor = ArgumentCaptor.forClass(AppendDeadLetterCommand.class);
        verify(useCase).append(captor.capture());
        assertThat(captor.getValue().messageId()).startsWith("auto-");
        assertThat(captor.getValue().tenantId()).isEqualTo(0L);
        assertThat(captor.getValue().originalExchange()).isNull();
        assertThat(captor.getValue().headersJson()).isNull();
    }

    @Test
    void fallsBackToSentinelTenantWhenHeaderIsMissingOrMalformed() {
        when(useCase.append(any())).thenReturn(true);

        MessageProperties absent = new MessageProperties();
        absent.setConsumerQueue("iam.audit.auth-login.dlq");
        listener.onDeadLetter(new Message("{}".getBytes(StandardCharsets.UTF_8), absent));

        MessageProperties malformed = new MessageProperties();
        malformed.setConsumerQueue("iam.audit.auth-login.dlq");
        malformed.setHeader("iam-tenant-id", "not-a-number");
        listener.onDeadLetter(new Message("{}".getBytes(StandardCharsets.UTF_8), malformed));

        MessageProperties nonPositive = new MessageProperties();
        nonPositive.setConsumerQueue("iam.audit.auth-login.dlq");
        nonPositive.setHeader("iam-tenant-id", 0L);
        listener.onDeadLetter(new Message("{}".getBytes(StandardCharsets.UTF_8), nonPositive));

        ArgumentCaptor<AppendDeadLetterCommand> captor = ArgumentCaptor.forClass(AppendDeadLetterCommand.class);
        verify(useCase, Mockito.times(3)).append(captor.capture());
        assertThat(captor.getAllValues()).extracting(AppendDeadLetterCommand::tenantId)
                .containsExactly(0L, 0L, 0L);
    }

    @Test
    void rethrowsPersistenceFailureSoTheDeliveryIsRetriedInsteadOfAcknowledged() {
        when(useCase.append(any())).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> listener.onDeadLetter(deadLettered("msg-2")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("database unavailable");
    }

    private static Message deadLettered(String messageId) {
        MessageProperties properties = new MessageProperties();
        properties.setMessageId(messageId);
        properties.setConsumerQueue("iam.audit.auth-login.dlq");
        properties.setHeader("iam-event-type", "auth.login.succeeded");
        properties.setHeader("iam-tenant-id", 1001L);

        Map<String, Object> death = new HashMap<>();
        death.put("queue", "iam.audit.auth-login");
        death.put("exchange", "iam.domain.events");
        death.put("reason", "rejected");
        death.put("routing-keys", List.of("auth.login.succeeded"));
        properties.setHeader("x-death", List.of(death));
        properties.setHeader("x-first-death-reason", "rejected");
        properties.setHeader("x-exception-message", "listener retries exhausted");

        String body = "{\"tenantId\":1001,\"userId\":2001}";
        return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }
}
