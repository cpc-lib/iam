package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.application.service.RecordSourcedAuditLogUseCase;
import cc.ivera.iam.audit.infrastructure.mq.UnifiedAuditEventListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.mq", name = "enabled", havingValue = "true")
public class UnifiedAuditMqConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public UnifiedAuditEventListener unifiedAuditEventListener(
            RecordSourcedAuditLogUseCase recordSourcedAuditLogUseCase,
            ObjectMapper objectMapper) {
        return new UnifiedAuditEventListener(recordSourcedAuditLogUseCase, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean(name = "unifiedAuditDlx")
    public DirectExchange unifiedAuditDlx(
            @Value("${iam.audit.unified.queue:iam.audit.unified}") String queueName) {
        return new DirectExchange(queueName + ".dlx", true, false);
    }

    @Bean
    @ConditionalOnMissingBean(name = "unifiedAuditDlq")
    public Queue unifiedAuditDlq(
            @Value("${iam.audit.unified.queue:iam.audit.unified}") String queueName) {
        return QueueBuilder.durable(queueName + ".dlq").build();
    }

    @Bean
    public Binding unifiedAuditDlqBinding(
            Queue unifiedAuditDlq,
            DirectExchange unifiedAuditDlx,
            @Value("${iam.audit.unified.queue:iam.audit.unified}") String queueName) {
        return BindingBuilder.bind(unifiedAuditDlq)
                .to(unifiedAuditDlx)
                .with(queueName + ".dlq");
    }

    @Bean
    @ConditionalOnMissingBean(name = "unifiedAuditQueue")
    public Queue unifiedAuditQueue(
            @Value("${iam.audit.unified.queue:iam.audit.unified}") String queueName) {
        return QueueBuilder.durable(queueName)
                .deadLetterExchange(queueName + ".dlx")
                .deadLetterRoutingKey(queueName + ".dlq")
                .build();
    }

    @Bean
    public Binding unifiedAuditEventBinding(
            Queue unifiedAuditQueue,
            TopicExchange iamDomainEventExchange) {
        return BindingBuilder.bind(unifiedAuditQueue)
                .to(iamDomainEventExchange)
                .with(UnifiedAuditEventListener.ROUTING_KEY);
    }
}
