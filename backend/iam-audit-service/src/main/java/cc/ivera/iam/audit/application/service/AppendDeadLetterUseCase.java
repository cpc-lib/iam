package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.command.AppendDeadLetterCommand;
import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Archives a broker dead-letter message into the durable ledger. The unique key
 * {@code (queueName, messageId)} makes repeated deliveries idempotent, which is
 * required because the listener acknowledges only after this call returns.
 */
public class AppendDeadLetterUseCase {

    private final DeadLetterRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public AppendDeadLetterUseCase(
            DeadLetterRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    public boolean append(AppendDeadLetterCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant now = clock.instant();
        DeadLetterMessage message = new DeadLetterMessage(
                idGenerator.nextId(),
                command.tenantId(),
                command.queueName(),
                command.messageId(),
                command.originalQueue(),
                command.originalExchange(),
                command.routingKey(),
                command.eventType(),
                command.payload(),
                command.headersJson(),
                command.errorCode(),
                command.errorMessage(),
                DeadLetterStatus.PENDING,
                0,
                null,
                now,
                now,
                null,
                null,
                0);
        return repository.append(message);
    }
}
