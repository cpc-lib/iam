package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.mq.DomainEventGateway;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.outbox.OutboxEventHandler;
import cc.ivera.iam.outbox.OutboxWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Login-projection outbox producer and conditional MQ relay wiring (SPEC §2.10). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class LoginProjectionOutboxConfiguration {

    @Bean
    @ConditionalOnMissingBean
    LoginProjectionOutboxEventCodec loginProjectionOutboxEventCodec(ObjectMapper objectMapper) {
        return new LoginProjectionOutboxEventCodec(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean(LoginProjectionOutboxPort.class)
    LoginProjectionOutboxPort loginProjectionOutboxPort(
            ObjectProvider<OutboxWriter> outboxWriter,
            LoginProjectionOutboxEventCodec codec,
            PositiveIdGenerator idGenerator) {
        return new JdbcLoginProjectionOutboxAppender(
                () -> outboxWriter.getIfAvailable(() -> {
                    throw new IllegalStateException(
                            "login projection append requires the JDBC outbox writer");
                }),
                codec,
                idGenerator);
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.mq", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean(name = "loginProjectionOutboxEventHandler")
    OutboxEventHandler loginProjectionOutboxEventHandler(
            LoginProjectionOutboxEventCodec codec,
            DomainEventGateway gateway) {
        return new LoginProjectionOutboxEventHandler(codec, gateway);
    }
}
