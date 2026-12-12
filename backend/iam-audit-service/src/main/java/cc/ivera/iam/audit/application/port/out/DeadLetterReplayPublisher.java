package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.DeadLetterMessage;

/**
 * Outbound port that republishes an archived dead-letter message onto its original
 * exchange/routing key so the owning consumer sees the same routing key as the
 * first delivery attempt.
 */
public interface DeadLetterReplayPublisher {

    void publish(DeadLetterMessage message);
}
