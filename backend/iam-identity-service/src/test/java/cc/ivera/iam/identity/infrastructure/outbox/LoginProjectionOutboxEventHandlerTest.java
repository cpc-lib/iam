package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.common.mq.DomainEvent;
import cc.ivera.iam.common.mq.DomainEventGateway;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.outbox.OutboxNonRetryableException;
import cc.ivera.iam.outbox.model.OutboxEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class LoginProjectionOutboxEventHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    private final LoginProjectionOutboxEventCodec codec =
            new LoginProjectionOutboxEventCodec(new ObjectMapper());
    private final DomainEventGateway gateway = mock(DomainEventGateway.class);
    private final LoginProjectionOutboxEventHandler handler =
            new LoginProjectionOutboxEventHandler(codec, gateway);

    @Test
    void validIdentityEventIsPublishedWithEncodedCompleteSnapshot() {
        IdentityProjectionCommand command = identityCommand();

        handler.handle(event(
                LoginProjectionOutboxPort.AGGREGATE_TYPE,
                command.identityId(),
                codec.encodeIdentity(command)));

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(gateway).publish(
                eq("iam.domain.events"),
                eq("identity.login-projection.changed"),
                captor.capture());
        DomainEvent published = captor.getValue();
        assertThat(published.eventId()).isEqualTo(7L);
        assertThat(published.tenantId()).isEqualTo(command.tenantId());
        assertThat(published.aggregateId()).isEqualTo(command.identityId());
        assertThat(published.payload())
                .containsEntry("scope", "IDENTITY")
                .containsEntry("userStatus", "ACTIVE")
                .containsEntry("tenantStatus", "ACTIVE")
                .containsEntry("identityStatus", "ACTIVE")
                .containsEntry("deleted", false)
                .containsEntry("identityKey", Base64.getEncoder().encodeToString(
                        command.identityKey().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void invalidAggregateTypeIsNotRetried() {
        IdentityProjectionCommand command = identityCommand();

        assertThatThrownBy(() -> handler.handle(event(
                "OTHER_AGGREGATE", command.identityId(), codec.encodeIdentity(command))))
                .isInstanceOf(OutboxNonRetryableException.class)
                .extracting(exception -> ((OutboxNonRetryableException) exception).failureCode())
                .isEqualTo("INVALID_EVENT_METADATA");
        verifyNoInteractions(gateway);
    }

    @Test
    void malformedPayloadIsNotRetried() {
        assertThatThrownBy(() -> handler.handle(event(
                LoginProjectionOutboxPort.AGGREGATE_TYPE,
                9001L,
                "{\"scope\":\"IDENTITY\"")))
                .isInstanceOf(OutboxNonRetryableException.class)
                .extracting(exception -> ((OutboxNonRetryableException) exception).failureCode())
                .isEqualTo("INVALID_EVENT_PAYLOAD");
        verifyNoInteractions(gateway);
    }

    @Test
    void metadataMismatchIsNotRetried() {
        IdentityProjectionCommand command = identityCommand();

        assertThatThrownBy(() -> handler.handle(event(
                LoginProjectionOutboxPort.AGGREGATE_TYPE,
                9999L,
                codec.encodeIdentity(command))))
                .isInstanceOf(OutboxNonRetryableException.class)
                .extracting(exception -> ((OutboxNonRetryableException) exception).failureCode())
                .isEqualTo("INVALID_EVENT_METADATA");
        verifyNoInteractions(gateway);
    }

    private static IdentityProjectionCommand identityCommand() {
        return new IdentityProjectionCommand(
                9001L,
                2001L,
                5001L,
                "acme",
                "EMAIL",
                "用户@example.com",
                "ACTIVE",
                "ACTIVE",
                "ACTIVE",
                false);
    }

    private static OutboxEvent event(String aggregateType, long aggregateId, String payload) {
        return new OutboxEvent(
                7L,
                7L,
                2001L,
                aggregateType,
                aggregateId,
                1L,
                LoginProjectionOutboxPort.EVENT_TYPE,
                LoginProjectionOutboxPort.SCHEMA_VERSION,
                payload,
                0,
                NOW);
    }
}
