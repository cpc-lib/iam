package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.infrastructure.mq.UnifiedAuditEventListener;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

import static org.assertj.core.api.Assertions.assertThat;

class UnifiedAuditMqConfigurationTest {

    @Test
    void declaresDurableQueueAndBindingForTheUnifiedRoutingKey() {
        UnifiedAuditMqConfiguration configuration = new UnifiedAuditMqConfiguration();
        Queue queue = configuration.unifiedAuditQueue("iam.audit.unified");
        TopicExchange exchange = new TopicExchange("iam.domain.events", true, false);

        Binding binding = configuration.unifiedAuditEventBinding(queue, exchange);

        assertThat(queue.isDurable()).isTrue();
        assertThat(binding.getRoutingKey()).isEqualTo(UnifiedAuditEventListener.ROUTING_KEY);
    }
}
