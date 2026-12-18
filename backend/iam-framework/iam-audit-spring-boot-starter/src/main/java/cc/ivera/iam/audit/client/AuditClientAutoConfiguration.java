package cc.ivera.iam.audit.client;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.mq.DomainEventGateway;
import cc.ivera.iam.common.mq.IamMqAutoConfiguration;
import cc.ivera.iam.outbox.OutboxAutoConfiguration;
import cc.ivera.iam.outbox.OutboxWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

/**
 * Wires the unified audit client into services that already run a local
 * outbox (spec §14.2.7). Services without an {@link OutboxWriter} simply get
 * no recorder bean; use cases depending on it then fail startup loudly
 * instead of silently skipping the audit trail.
 */
@AutoConfiguration(
        after = {
                OutboxAutoConfiguration.class,
                IamMqAutoConfiguration.class,
                JacksonAutoConfiguration.class
        })
@EnableConfigurationProperties(AuditClientProperties.class)
public class AuditClientAutoConfiguration {

    @Bean
    @ConditionalOnProperty(
            prefix = "iam.audit.client", name = "enabled", havingValue = "true", matchIfMissing = true)
    @ConditionalOnBean({OutboxWriter.class, PositiveIdGenerator.class, ObjectMapper.class})
    @ConditionalOnMissingBean(AuditEventRecorder.class)
    AuditEventRecorder auditEventRecorder(
            OutboxWriter outboxWriter,
            PositiveIdGenerator idGenerator,
            ObjectMapper objectMapper,
            ObjectProvider<Clock> clocks,
            AuditClientProperties properties) {
        properties.validateWhenEnabled();
        return new OutboxAuditEventRecorder(
                outboxWriter,
                idGenerator,
                objectMapper,
                clocks.getIfUnique(Clock::systemUTC),
                properties.getSourceService());
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "iam.audit.client", name = "enabled", havingValue = "true", matchIfMissing = true)
    @ConditionalOnBean({DomainEventGateway.class, ObjectMapper.class})
    @ConditionalOnMissingBean(AuditEventOutboxRelayHandler.class)
    AuditEventOutboxRelayHandler auditEventOutboxRelayHandler(
            DomainEventGateway gateway,
            ObjectMapper objectMapper,
            AuditClientProperties properties) {
        return new AuditEventOutboxRelayHandler(gateway, objectMapper, properties.getExchange());
    }
}
