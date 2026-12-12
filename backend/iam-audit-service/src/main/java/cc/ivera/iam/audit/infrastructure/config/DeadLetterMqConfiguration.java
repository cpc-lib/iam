package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.audit.application.service.AppendDeadLetterUseCase;
import cc.ivera.iam.audit.infrastructure.metrics.DeadLetterQueueDepthMetrics;
import cc.ivera.iam.audit.infrastructure.mq.DeadLetterArchiveListener;
import cc.ivera.iam.audit.infrastructure.mq.DeadLetterProperties;
import cc.ivera.iam.audit.infrastructure.mq.DeadLetterQueues;
import cc.ivera.iam.audit.infrastructure.purge.ScheduledDeadLetterCleanupTask;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * Wires the DLQ side of the dead-letter console: the archive listener, the queue depth
 * gauge and the resolved-record cleanup. Everything here requires an explicit
 * {@code iam.mq.enabled=true} plus {@code iam.mq.dead-letter.enabled=true}, so services
 * without a broker never start a listener container or touch the ledger.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.mq", name = {"enabled", "dead-letter.enabled"}, havingValue = "true")
@EnableScheduling
public class DeadLetterMqConfiguration {

    @Bean("iamDeadLetterQueues")
    public DeadLetterQueues iamDeadLetterQueues(DeadLetterProperties properties) {
        return new DeadLetterQueues(properties.getQueues());
    }

    @Bean
    public DeadLetterArchiveListener deadLetterArchiveListener(
            AppendDeadLetterUseCase appendDeadLetterUseCase,
            ObjectMapper objectMapper) {
        return new DeadLetterArchiveListener(appendDeadLetterUseCase, objectMapper);
    }

    @Bean
    public ScheduledDeadLetterCleanupTask scheduledDeadLetterCleanupTask(
            DeadLetterRepository deadLetterRepository,
            Clock auditClock,
            DeadLetterProperties properties) {
        return new ScheduledDeadLetterCleanupTask(
                deadLetterRepository,
                auditClock,
                properties.getRetentionDays(),
                properties.getCleanupBatchSize());
    }

    @Bean
    public DeadLetterQueueDepthMetrics deadLetterQueueDepthMetrics(
            ObjectProvider<AmqpAdmin> amqpAdminProvider,
            DeadLetterQueues deadLetterQueues,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            DeadLetterProperties properties) {
        DeadLetterQueueDepthMetrics metrics = new DeadLetterQueueDepthMetrics(
                amqpAdminProvider.getIfAvailable(),
                deadLetterQueues,
                meterRegistryProvider.getIfAvailable(),
                properties.getDepthAlertThreshold());
        metrics.registerGauges();
        return metrics;
    }
}
