package cc.ivera.iam.auth.infrastructure.config;

import cc.ivera.iam.auth.infrastructure.mq.LoginProjectionEventListener;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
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
public class LoginProjectionMqConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LoginProjectionEventListener loginProjectionEventListener(
            AuthPersistenceMapper mapper,
            ObjectMapper objectMapper) {
        return new LoginProjectionEventListener(mapper, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean(name = "loginProjectionDlx")
    public DirectExchange loginProjectionDlx(
            @Value("${iam.auth.login-projection.queue:iam.auth.login-projection}") String queueName) {
        return new DirectExchange(queueName + ".dlx", true, false);
    }

    @Bean
    @ConditionalOnMissingBean(name = "loginProjectionDlq")
    public Queue loginProjectionDlq(
            @Value("${iam.auth.login-projection.queue:iam.auth.login-projection}") String queueName) {
        return QueueBuilder.durable(queueName + ".dlq").build();
    }

    @Bean
    public Binding loginProjectionDlqBinding(
            Queue loginProjectionDlq,
            DirectExchange loginProjectionDlx,
            @Value("${iam.auth.login-projection.queue:iam.auth.login-projection}") String queueName) {
        return BindingBuilder.bind(loginProjectionDlq)
                .to(loginProjectionDlx)
                .with(queueName + ".dlq");
    }

    @Bean
    @ConditionalOnMissingBean(name = "loginProjectionQueue")
    public Queue loginProjectionQueue(
            @Value("${iam.auth.login-projection.queue:iam.auth.login-projection}") String queueName) {
        return QueueBuilder.durable(queueName)
                .deadLetterExchange(queueName + ".dlx")
                .deadLetterRoutingKey(queueName + ".dlq")
                .build();
    }

    @Bean
    public Binding loginProjectionBinding(
            Queue loginProjectionQueue,
            TopicExchange iamDomainEventExchange) {
        return BindingBuilder.bind(loginProjectionQueue)
                .to(iamDomainEventExchange)
                .with(LoginProjectionEventListener.ROUTING_KEY);
    }
}
