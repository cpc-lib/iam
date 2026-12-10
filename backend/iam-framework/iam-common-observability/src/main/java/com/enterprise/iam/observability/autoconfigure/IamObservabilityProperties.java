package com.enterprise.iam.observability.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "iam.observability")
public class IamObservabilityProperties {

    private boolean enabled = true;
    private String environment = "default";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEnvironment() {
        return environment;
    }

    public void setEnvironment(String environment) {
        this.environment = environment == null || environment.isBlank() ? "default" : environment.trim();
    }
}
