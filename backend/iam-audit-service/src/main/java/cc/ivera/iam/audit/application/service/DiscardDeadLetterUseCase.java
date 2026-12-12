package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterNotFoundException;
import cc.ivera.iam.audit.domain.model.DeadLetterStateException;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;

import java.time.Clock;
import java.util.Objects;

/** Manual discard of an archived dead letter that must not be replayed. */
public class DiscardDeadLetterUseCase {

    private final DeadLetterRepository repository;
    private final Clock clock;

    public DiscardDeadLetterUseCase(DeadLetterRepository repository, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
    }

    public DeadLetterMessage discard(long tenantId, long deadLetterId, long operatorId, String note) {
        DeadLetterMessage message = repository.findById(tenantId, deadLetterId)
                .orElseThrow(() -> new DeadLetterNotFoundException(deadLetterId));
        DeadLetterMessage resolved = message.discard(operatorId, note, clock.instant());
        if (!repository.resolve(resolved)) {
            DeadLetterStatus current = repository.findById(tenantId, deadLetterId)
                    .map(DeadLetterMessage::status)
                    .orElse(DeadLetterStatus.PENDING);
            throw new DeadLetterStateException(deadLetterId, current, "discard");
        }
        return resolved;
    }
}
