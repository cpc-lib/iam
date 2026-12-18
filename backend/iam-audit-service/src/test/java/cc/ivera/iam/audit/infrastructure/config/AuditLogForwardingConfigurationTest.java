package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.infrastructure.forwarding.LoggingAuditLogForwarder;
import cc.ivera.iam.audit.infrastructure.forwarding.NoopAuditLogForwarder;
import cc.ivera.iam.audit.infrastructure.forwarding.WebhookAuditLogForwarder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditLogForwardingConfigurationTest {

    private final AuditLogForwardingConfiguration configuration = new AuditLogForwardingConfiguration();

    @Test
    void defaultsToNoopForwarder() {
        assertThat(configuration.auditLogForwarder("none", "")).isInstanceOf(NoopAuditLogForwarder.class);
    }

    @Test
    void logModeProducesLoggingForwarder() {
        assertThat(configuration.auditLogForwarder("log", "")).isInstanceOf(LoggingAuditLogForwarder.class);
    }

    @Test
    void webhookModeProducesWebhookForwarderWhenUrlConfigured() {
        assertThat(configuration.auditLogForwarder("webhook", "https://siem.example/audit"))
                .isInstanceOf(WebhookAuditLogForwarder.class);
    }

    @Test
    void webhookModeFailsFastWithoutUrl() {
        assertThatThrownBy(() -> configuration.auditLogForwarder("webhook", ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> configuration.auditLogForwarder("webhook", "   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsUnknownMode() {
        assertThatThrownBy(() -> configuration.auditLogForwarder("kafka", ""))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
