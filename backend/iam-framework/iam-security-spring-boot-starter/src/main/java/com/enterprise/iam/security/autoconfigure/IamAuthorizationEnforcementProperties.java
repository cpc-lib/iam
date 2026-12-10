package com.enterprise.iam.security.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Fail-Closed business PEP settings (SPEC 1.5). When enabled, every handler
 * annotated with {@code @RequirePermission} is checked against the PDP.
 */
@ConfigurationProperties("iam.security.authorization")
public class IamAuthorizationEnforcementProperties {

    private boolean enabled = false;

    private String decisionUrl = "";

    private String internalTokenHeader = "X-IAM-Internal-Token";

    private String internalToken = "";

    private Duration timeout = Duration.ofSeconds(2);

    public void validateEnabledConfiguration() {
        if (decisionUrl == null || decisionUrl.isBlank()) {
            throw new IllegalStateException(
                    "iam.security.authorization.decision-url must be configured when enforcement is enabled");
        }
        if (internalToken == null || internalToken.trim().length() < 16) {
            throw new IllegalStateException(
                    "iam.security.authorization.internal-token must be at least 16 characters when enforcement is enabled");
        }
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            throw new IllegalStateException(
                    "iam.security.authorization.timeout must be positive");
        }
        if (internalTokenHeader == null || internalTokenHeader.isBlank()) {
            internalTokenHeader = "X-IAM-Internal-Token";
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getDecisionUrl() {
        return decisionUrl;
    }

    public void setDecisionUrl(String decisionUrl) {
        this.decisionUrl = decisionUrl;
    }

    public String getInternalTokenHeader() {
        return internalTokenHeader;
    }

    public void setInternalTokenHeader(String internalTokenHeader) {
        this.internalTokenHeader = internalTokenHeader;
    }

    public String getInternalToken() {
        return internalToken;
    }

    public void setInternalToken(String internalToken) {
        this.internalToken = internalToken;
    }

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }
}
