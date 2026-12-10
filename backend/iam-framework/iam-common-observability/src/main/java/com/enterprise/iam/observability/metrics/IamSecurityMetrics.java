package com.enterprise.iam.observability.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import java.time.Duration;
import java.util.Objects;

/**
 * Standardized Micrometer metrics facade for IAM security and governance telemetry.
 */
public final class IamSecurityMetrics {

    public static final String METRIC_PEP_DECISIONS = "iam.pep.decisions";
    public static final String METRIC_PEP_DECISION_DURATION = "iam.pep.decision.duration";
    public static final String METRIC_PDP_DECISIONS = "iam.pdp.decisions";
    public static final String METRIC_PDP_DECISION_DURATION = "iam.pdp.decision.duration";
    public static final String METRIC_AUTH_ATTEMPTS = "iam.auth.login.attempts";
    public static final String METRIC_AUTH_REFRESH_ATTEMPTS = "iam.auth.refresh.attempts";

    private final MeterRegistry meterRegistry;

    public IamSecurityMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
    }

    public void recordPepDecision(String resource, String operation, String outcome, Duration duration) {
        String safeResource = sanitizeTag(resource);
        String safeOperation = sanitizeTag(operation);
        String safeOutcome = sanitizeTag(outcome);
        Counter.builder(METRIC_PEP_DECISIONS)
                .description("Count of server-side PEP authorization enforcement outcomes")
                .tag("resource", safeResource)
                .tag("operation", safeOperation)
                .tag("outcome", safeOutcome)
                .register(meterRegistry)
                .increment();
        if (duration != null && !duration.isNegative()) {
            Timer.builder(METRIC_PEP_DECISION_DURATION)
                    .description("Latency of server-side PEP authorization decisions")
                    .tag("resource", safeResource)
                    .tag("operation", safeOperation)
                    .tag("outcome", safeOutcome)
                    .register(meterRegistry)
                    .record(duration);
        }
    }

    public void recordAuthAttempt(String outcome) {
        Counter.builder(METRIC_AUTH_ATTEMPTS)
                .description("Count of IAM authentication login outcomes")
                .tag("outcome", sanitizeTag(outcome))
                .register(meterRegistry)
                .increment();
    }

    public void recordRefreshAttempt(String outcome) {
        Counter.builder(METRIC_AUTH_REFRESH_ATTEMPTS)
                .description("Count of IAM refresh token rotation outcomes")
                .tag("outcome", sanitizeTag(outcome))
                .register(meterRegistry)
                .increment();
    }

    public void recordPdpDecision(String decision, String reason, Duration duration) {
        String safeDecision = sanitizeTag(decision);
        String safeReason = sanitizeTag(reason);
        Counter.builder(METRIC_PDP_DECISIONS)
                .description("Count of PDP authorization engine decisions")
                .tag("decision", safeDecision)
                .tag("reason", safeReason)
                .register(meterRegistry)
                .increment();
        if (duration != null && !duration.isNegative()) {
            Timer.builder(METRIC_PDP_DECISION_DURATION)
                    .description("Latency of PDP authorization engine evaluation")
                    .tag("decision", safeDecision)
                    .register(meterRegistry)
                    .record(duration);
        }
    }

    private static String sanitizeTag(String value) {
        return (value == null || value.isBlank()) ? "unknown" : value.trim();
    }
}
