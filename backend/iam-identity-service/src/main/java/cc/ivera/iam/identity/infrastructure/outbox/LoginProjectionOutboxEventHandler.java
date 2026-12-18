package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.common.mq.DomainEvent;
import cc.ivera.iam.common.mq.DomainEventGateway;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.outbox.OutboxEventHandler;
import cc.ivera.iam.outbox.OutboxNonRetryableException;
import cc.ivera.iam.outbox.model.OutboxEvent;

import java.util.Map;
import java.util.Objects;

/** Republishes validated login-projection snapshots to the domain-event exchange. */
public final class LoginProjectionOutboxEventHandler implements OutboxEventHandler {

    static final String EXCHANGE = "iam.domain.events";
    static final String ROUTING_KEY = LoginProjectionOutboxPort.EVENT_TYPE;

    private final LoginProjectionOutboxEventCodec codec;
    private final DomainEventGateway gateway;

    public LoginProjectionOutboxEventHandler(
            LoginProjectionOutboxEventCodec codec,
            DomainEventGateway gateway) {
        this.codec = Objects.requireNonNull(codec, "codec must not be null");
        this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    }

    @Override
    public String eventType() {
        return LoginProjectionOutboxPort.EVENT_TYPE;
    }

    @Override
    public int schemaVersion() {
        return LoginProjectionOutboxPort.SCHEMA_VERSION;
    }

    @Override
    public void handle(OutboxEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        if (!LoginProjectionOutboxPort.AGGREGATE_TYPE.equals(event.aggregateType())
                || !eventType().equals(event.eventType())) {
            throw new OutboxNonRetryableException("INVALID_EVENT_METADATA");
        }

        Map<String, Object> payload;
        try {
            payload = codec.decodeToMap(event.payload());
        } catch (LoginProjectionOutboxEventCodec.EventFormatException | IllegalArgumentException exception) {
            throw new OutboxNonRetryableException("INVALID_EVENT_PAYLOAD", exception);
        }

        long tenantId = ((Number) payload.get("tenantId")).longValue();
        long aggregateId = "TENANT".equals(payload.get("scope"))
                ? tenantId
                : ((Number) payload.get("identityId")).longValue();
        if (event.tenantId() != tenantId
                || event.aggregateId() != aggregateId
                || event.aggregateVersion() != 1L) {
            throw new OutboxNonRetryableException("INVALID_EVENT_METADATA");
        }

        gateway.publish(EXCHANGE, ROUTING_KEY, new DomainEvent(
                event.eventId(),
                event.eventType(),
                event.schemaVersion(),
                event.tenantId(),
                event.aggregateType(),
                event.aggregateId(),
                event.createdAt(),
                payload));
    }
}
