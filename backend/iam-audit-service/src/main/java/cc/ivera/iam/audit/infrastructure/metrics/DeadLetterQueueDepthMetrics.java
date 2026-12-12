package cc.ivera.iam.audit.infrastructure.metrics;

import cc.ivera.iam.audit.infrastructure.mq.DeadLetterQueues;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Exposes {@code iam.mq.dlq.depth} per dead-letter queue and raises a WARN log once a
 * queue crosses the operator threshold. Broker reads are polled instead of computed on
 * scrape so the actuator endpoint never blocks on an AMQP round trip; a broker outage
 * only degrades the gauge value (last known depth) and never fails the application.
 */
public final class DeadLetterQueueDepthMetrics {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterQueueDepthMetrics.class);

    private final AmqpAdmin amqpAdmin;
    private final DeadLetterQueues deadLetterQueues;
    private final MeterRegistry meterRegistry;
    private final int alertThreshold;
    private final Map<String, AtomicLong> depths = new ConcurrentHashMap<>();

    public DeadLetterQueueDepthMetrics(
            AmqpAdmin amqpAdmin,
            DeadLetterQueues deadLetterQueues,
            MeterRegistry meterRegistry,
            int alertThreshold) {
        this.amqpAdmin = amqpAdmin;
        this.deadLetterQueues = deadLetterQueues;
        this.meterRegistry = meterRegistry;
        this.alertThreshold = alertThreshold;
    }

    public void registerGauges() {
        if (meterRegistry == null) {
            return;
        }
        for (String queue : deadLetterQueues.list()) {
            AtomicLong depth = depthOf(queue);
            Gauge.builder("iam.mq.dlq.depth", depth, AtomicLong::doubleValue)
                    .tag("queue", queue)
                    .description("Messages waiting in a dead-letter queue")
                    .register(meterRegistry);
        }
    }

    @Scheduled(fixedDelayString = "${iam.mq.dead-letter.depth-poll-interval:30s}",
            initialDelayString = "${iam.mq.dead-letter.depth-poll-interval:30s}")
    public void poll() {
        for (String queue : deadLetterQueues.list()) {
            depthOf(queue).set(readDepth(queue));
        }
    }

    private long readDepth(String queue) {
        if (amqpAdmin == null) {
            return 0L;
        }
        try {
            QueueInformation information = amqpAdmin.getQueueInfo(queue);
            long depth = information == null ? 0L : information.getMessageCount();
            if (depth >= alertThreshold) {
                log.warn("dead letter queue {} depth {} reached alert threshold {}",
                        queue, depth, alertThreshold);
            }
            return depth;
        } catch (RuntimeException exception) {
            log.warn("failed to read amqp queue depth for {}: {}", queue, exception.getMessage());
            return depthOf(queue).get();
        }
    }

    private AtomicLong depthOf(String queue) {
        return depths.computeIfAbsent(queue, key -> new AtomicLong());
    }

    /** Read-only snapshot used by tests. */
    public long currentDepth(String queue) {
        return depthOf(queue).get();
    }
}
