package cc.ivera.iam.audit.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.regex.Pattern;

/**
 * Configuration for the unified audit client (spec §14.2.7).
 * {@code source-service} is mandatory whenever the client is enabled so every
 * audit row can be attributed to its producing service.
 */
@ConfigurationProperties("iam.audit.client")
public final class AuditClientProperties {

    private static final Pattern SOURCE_SERVICE = Pattern.compile("^[a-z][a-z0-9-]{1,63}$");

    private boolean enabled = true;
    private String sourceService;
    private String exchange = "iam.domain.events";

    public void validateWhenEnabled() {
        if (!enabled) {
            return;
        }
        if (sourceService == null || !SOURCE_SERVICE.matcher(sourceService).matches()) {
            throw new IllegalStateException(
                    "iam.audit.client.source-service is required when the audit client is enabled"
                            + " and must match ^[a-z][a-z0-9-]{1,63}$");
        }
        if (exchange == null || exchange.isBlank()) {
            throw new IllegalStateException("iam.audit.client.exchange must not be blank");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSourceService() {
        return sourceService;
    }

    public void setSourceService(String sourceService) {
        this.sourceService = sourceService;
    }

    public String getExchange() {
        return exchange;
    }

    public void setExchange(String exchange) {
        this.exchange = exchange;
    }
}
