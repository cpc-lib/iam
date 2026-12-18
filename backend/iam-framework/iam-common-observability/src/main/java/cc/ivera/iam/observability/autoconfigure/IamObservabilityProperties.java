package cc.ivera.iam.observability.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "iam.observability")
public class IamObservabilityProperties {

    private boolean enabled = true;
    private String environment = "default";
    private boolean otelExportEnabled = false;
    private String otlpEndpoint = "";
    private double traceSamplingProbability = 0.1d;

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

    public boolean isOtelExportEnabled() {
        return otelExportEnabled;
    }

    public void setOtelExportEnabled(boolean otelExportEnabled) {
        this.otelExportEnabled = otelExportEnabled;
    }

    public String getOtlpEndpoint() {
        return otlpEndpoint;
    }

    public void setOtlpEndpoint(String otlpEndpoint) {
        this.otlpEndpoint = otlpEndpoint == null ? "" : otlpEndpoint.trim();
    }

    public double getTraceSamplingProbability() {
        return traceSamplingProbability;
    }

    public void setTraceSamplingProbability(double traceSamplingProbability) {
        this.traceSamplingProbability = Math.max(0.0d, Math.min(1.0d, traceSamplingProbability));
    }

    /** DEF-193 Fail-Closed: fail fast if OTel export is enabled without an explicit OTLP endpoint. */
    @jakarta.annotation.PostConstruct
    public void validate() {
        if (otelExportEnabled && (otlpEndpoint == null || otlpEndpoint.isBlank())) {
            throw new IllegalStateException(
                    "iam.observability.otlp-endpoint must be configured when otel-export-enabled=true");
        }
    }
}
