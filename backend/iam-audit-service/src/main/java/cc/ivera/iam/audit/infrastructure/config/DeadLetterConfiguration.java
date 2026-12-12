package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.application.port.out.DeadLetterReplayPublisher;
import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.audit.application.service.AppendDeadLetterUseCase;
import cc.ivera.iam.audit.application.service.DiscardDeadLetterUseCase;
import cc.ivera.iam.audit.application.service.ListDeadLettersUseCase;
import cc.ivera.iam.audit.application.service.ReplayDeadLetterUseCase;
import cc.ivera.iam.audit.domain.model.DeadLetterReplayUnavailableException;
import cc.ivera.iam.audit.infrastructure.mq.DeadLetterProperties;
import cc.ivera.iam.audit.infrastructure.mq.RabbitDeadLetterReplayPublisher;
import cc.ivera.iam.audit.infrastructure.persistence.JdbcDeadLetterRepository;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.DeadLetterPersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Wires the MQ dead-letter ledger and its use cases. The console (query / replay /
 * discard) stays available without a broker so operators can always inspect history,
 * but replay fails closed with {@code IAM_DEAD_LETTER_REPLAY_DISABLED} when messaging
 * is switched off for the service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(DeadLetterProperties.class)
public class DeadLetterConfiguration {

    @Bean
    public DeadLetterRepository deadLetterRepository(DeadLetterPersistenceMapper mapper) {
        return new JdbcDeadLetterRepository(mapper);
    }

    @Bean
    public AppendDeadLetterUseCase appendDeadLetterUseCase(
            DeadLetterRepository deadLetterRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock auditClock) {
        return new AppendDeadLetterUseCase(deadLetterRepository, positiveIdGenerator, auditClock);
    }

    @Bean
    public ListDeadLettersUseCase listDeadLettersUseCase(DeadLetterRepository deadLetterRepository) {
        return new ListDeadLettersUseCase(deadLetterRepository);
    }

    @Bean
    public ReplayDeadLetterUseCase replayDeadLetterUseCase(
            DeadLetterRepository deadLetterRepository,
            DeadLetterReplayPublisher deadLetterReplayPublisher,
            Clock auditClock) {
        return new ReplayDeadLetterUseCase(deadLetterRepository, deadLetterReplayPublisher, auditClock);
    }

    @Bean
    public DiscardDeadLetterUseCase discardDeadLetterUseCase(
            DeadLetterRepository deadLetterRepository,
            Clock auditClock) {
        return new DiscardDeadLetterUseCase(deadLetterRepository, auditClock);
    }

    @Bean
    public DeadLetterReplayPublisher deadLetterReplayPublisher(
            ObjectProvider<RabbitTemplate> rabbitTemplateProvider,
            ObjectMapper objectMapper) {
        RabbitTemplate rabbitTemplate = rabbitTemplateProvider.getIfAvailable();
        if (rabbitTemplate == null) {
            return message -> {
                throw new DeadLetterReplayUnavailableException("IAM_DEAD_LETTER_REPLAY_DISABLED");
            };
        }
        return new RabbitDeadLetterReplayPublisher(rabbitTemplate, objectMapper);
    }
}
