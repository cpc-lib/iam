package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.audit.application.query.DeadLetterQuery;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterNotFoundException;

import java.util.List;
import java.util.Objects;

/** Lists archived dead letters visible to the trusted tenant. */
public class ListDeadLettersUseCase {

    private final DeadLetterRepository repository;

    public ListDeadLettersUseCase(DeadLetterRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public List<DeadLetterMessage> list(DeadLetterQuery query) {
        Objects.requireNonNull(query, "query must not be null");
        return repository.findByCriteria(query);
    }

    public DeadLetterMessage get(long tenantId, long deadLetterId) {
        return repository.findById(tenantId, deadLetterId)
                .orElseThrow(() -> new DeadLetterNotFoundException(deadLetterId));
    }
}
