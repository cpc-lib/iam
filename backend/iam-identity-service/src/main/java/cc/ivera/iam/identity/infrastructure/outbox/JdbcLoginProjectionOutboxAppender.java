package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.outbox.OutboxWriter;
import cc.ivera.iam.outbox.model.OutboxEventToAppend;

import java.time.Instant;
import java.util.Objects;
import java.util.function.Supplier;

/** Writes login-projection snapshots to the local outbox without opening a transaction. */
public final class JdbcLoginProjectionOutboxAppender implements LoginProjectionOutboxPort {

    private static final long AGGREGATE_VERSION = 1L;

    private final Supplier<OutboxWriter> writer;
    private final LoginProjectionOutboxEventCodec codec;
    private final PositiveIdGenerator idGenerator;

    public JdbcLoginProjectionOutboxAppender(
            Supplier<OutboxWriter> writer,
            LoginProjectionOutboxEventCodec codec,
            PositiveIdGenerator idGenerator) {
        this.writer = Objects.requireNonNull(writer, "writer must not be null");
        this.codec = Objects.requireNonNull(codec, "codec must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
    }

    @Override
    public void appendIdentityChanged(IdentityProjectionCommand command, Instant occurredAt) {
        Objects.requireNonNull(command, "command must not be null");
        append(command.tenantId(), command.identityId(), codec.encodeIdentity(command), occurredAt);
    }

    @Override
    public void appendTenantChanged(TenantProjectionCommand command, Instant occurredAt) {
        Objects.requireNonNull(command, "command must not be null");
        append(command.tenantId(), command.tenantId(), codec.encodeTenant(command), occurredAt);
    }

    private void append(long tenantId, long aggregateId, String payload, Instant occurredAt) {
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        long eventId = idGenerator.nextId();
        writer.get().append(new OutboxEventToAppend(
                eventId,
                eventId,
                tenantId,
                AGGREGATE_TYPE,
                aggregateId,
                AGGREGATE_VERSION,
                EVENT_TYPE,
                SCHEMA_VERSION,
                payload,
                occurredAt));
    }
}
