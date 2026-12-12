package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.DeadLetterReplayPublisher;
import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterNotFoundException;
import cc.ivera.iam.audit.domain.model.DeadLetterNotReplayableException;
import cc.ivera.iam.audit.domain.model.DeadLetterStateException;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;

import java.time.Clock;
import java.util.Objects;

/**
 * Manual replay of an archived dead letter.
 *
 * <p>Ordering is deliberate: the message is republished <em>before</em> the ledger
 * compare-and-set. If the publish fails nothing changes and the record stays
 * {@code PENDING} for another attempt (Fail-Closed). If two operators race, the
 * losing compare-and-set surfaces as a conflict; the worst case is one duplicate
 * delivery, which consumers already tolerate through idempotent handling.</p>
 */
public class ReplayDeadLetterUseCase {

    private final DeadLetterRepository repository;
    private final DeadLetterReplayPublisher publisher;
    private final Clock clock;

    public ReplayDeadLetterUseCase(
            DeadLetterRepository repository,
            DeadLetterReplayPublisher publisher,
            Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.publisher = Objects.requireNonNull(publisher);
        this.clock = Objects.requireNonNull(clock);
    }

    public DeadLetterMessage replay(long tenantId, long deadLetterId, long operatorId, String note) {
        DeadLetterMessage message = repository.findById(tenantId, deadLetterId)
                .orElseThrow(() -> new DeadLetterNotFoundException(deadLetterId));
        if (!message.isReplayable()) {
            throw new DeadLetterNotReplayableException(deadLetterId);
        }
        DeadLetterMessage resolved = message.replay(operatorId, note, clock.instant());
        publisher.publish(resolved);
        if (!repository.resolve(resolved)) {
            DeadLetterStatus current = repository.findById(tenantId, deadLetterId)
                    .map(DeadLetterMessage::status)
                    .orElse(DeadLetterStatus.PENDING);
            throw new DeadLetterStateException(deadLetterId, current, "replay");
        }
        return resolved;
    }
}
