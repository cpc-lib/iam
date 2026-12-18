package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.application.port.out.AuditLogForwarder;
import cc.ivera.iam.audit.infrastructure.forwarding.LoggingAuditLogForwarder;
import cc.ivera.iam.audit.infrastructure.forwarding.NoopAuditLogForwarder;
import cc.ivera.iam.audit.infrastructure.forwarding.WebhookAuditLogForwarder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Locale;

/**
 * SIEM egress wiring (spec §14.2.7). Defaults to {@code none} (Fail-Closed);
 * {@code webhook} fails startup unless the webhook URL is configured.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
public class AuditLogForwardingConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AuditLogForwarder auditLogForwarder(
            @Value("${iam.audit.forwarding.mode:none}") String mode,
            @Value("${iam.audit.forwarding.webhook.url:}") String webhookUrl) {
        return switch (mode.trim().toLowerCase(Locale.ROOT)) {
            case "none" -> new NoopAuditLogForwarder();
            case "log" -> new LoggingAuditLogForwarder();
            case "webhook" -> new WebhookAuditLogForwarder(webhookUrl);
            default -> throw new IllegalArgumentException(
                    "iam.audit.forwarding.mode must be one of none|log|webhook");
        };
    }
}
