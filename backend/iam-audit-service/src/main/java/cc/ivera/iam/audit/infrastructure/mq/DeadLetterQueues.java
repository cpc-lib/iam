package cc.ivera.iam.audit.infrastructure.mq;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Normalized dead-letter queue names exposed to the {@code @RabbitListener} SpEL. */
public final class DeadLetterQueues {

    private final List<String> queues;
    private final String[] names;

    public DeadLetterQueues(List<String> configuredQueues) {
        Set<String> normalized = new LinkedHashSet<>();
        if (configuredQueues != null) {
            for (String queue : configuredQueues) {
                if (queue != null && !queue.isBlank()) {
                    normalized.add(queue.trim());
                }
            }
        }
        this.queues = List.copyOf(normalized);
        this.names = this.queues.toArray(String[]::new);
    }

    /** Used from {@code @RabbitListener(queues = "#{@iamDeadLetterQueues.names()}")}. */
    public String[] names() {
        return names.clone();
    }

    public List<String> list() {
        return queues;
    }
}
