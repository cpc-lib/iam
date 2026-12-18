package cc.ivera.iam.auth.infrastructure.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("iam.auth.session-issuance")
public final class SessionIssuanceProperties {

    private boolean enabled;
    private Integer nodeId;
    private Duration idleTtl = Duration.ofDays(1);
    private Duration absoluteTtl = Duration.ofDays(30);
    private Duration refreshTokenTtl = Duration.ofDays(14);
    private int maximumConcurrentSessions = 10;
    private Duration transactionTimeout = Duration.ofSeconds(5);
    private Duration loginDeliveryConfirmationTtl = Duration.ofSeconds(60);
    private Duration orphanReconciliationPollDelay = Duration.ofSeconds(10);
    private int orphanReconciliationBatchSize = 50;

    public void validateEnabled() {
        if (!enabled) {
            return;
        }
        if (nodeId == null || nodeId < 0 || nodeId > 1_023) {
            throw new IllegalStateException(
                    "iam.auth.session-issuance.node-id must be explicitly set to 0..1023");
        }
        requireWholeSecondDuration(idleTtl, Duration.ofMinutes(1),
                Duration.ofDays(30), "idle-ttl");
        requireWholeSecondDuration(absoluteTtl, idleTtl,
                Duration.ofDays(90), "absolute-ttl");
        requireWholeSecondDuration(refreshTokenTtl, Duration.ofMinutes(1),
                absoluteTtl, "refresh-token-ttl");
        requireWholeSecondDuration(transactionTimeout, Duration.ofSeconds(1),
                Duration.ofSeconds(30), "transaction-timeout");
        requireWholeSecondDuration(loginDeliveryConfirmationTtl, Duration.ofSeconds(10),
                Duration.ofMinutes(10), "login-delivery-confirmation-ttl");
        requireWholeSecondDuration(orphanReconciliationPollDelay, Duration.ofSeconds(1),
                Duration.ofMinutes(1), "orphan-reconciliation-poll-delay");
        if (maximumConcurrentSessions < 1 || maximumConcurrentSessions > 100) {
            throw new IllegalStateException(
                    "iam.auth.session-issuance.maximum-concurrent-sessions must be 1..100");
        }
        if (orphanReconciliationBatchSize < 1 || orphanReconciliationBatchSize > 500) {
            throw new IllegalStateException(
                    "iam.auth.session-issuance.orphan-reconciliation-batch-size must be 1..500");
        }
    }

    private static void requireWholeSecondDuration(
            Duration value,
            Duration minimum,
            Duration maximum,
            String name) {
        if (value == null || value.compareTo(minimum) < 0
                || value.compareTo(maximum) > 0 || value.toNanosPart() != 0) {
            throw new IllegalStateException(
                    "iam.auth.session-issuance." + name
                            + " is outside its whole-second range");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Integer getNodeId() {
        return nodeId;
    }

    public void setNodeId(Integer nodeId) {
        this.nodeId = nodeId;
    }

    public Duration getIdleTtl() {
        return idleTtl;
    }

    public void setIdleTtl(Duration idleTtl) {
        this.idleTtl = idleTtl;
    }

    public Duration getAbsoluteTtl() {
        return absoluteTtl;
    }

    public void setAbsoluteTtl(Duration absoluteTtl) {
        this.absoluteTtl = absoluteTtl;
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public void setRefreshTokenTtl(Duration refreshTokenTtl) {
        this.refreshTokenTtl = refreshTokenTtl;
    }

    public int getMaximumConcurrentSessions() {
        return maximumConcurrentSessions;
    }

    public void setMaximumConcurrentSessions(int maximumConcurrentSessions) {
        this.maximumConcurrentSessions = maximumConcurrentSessions;
    }

    public Duration getTransactionTimeout() {
        return transactionTimeout;
    }

    public void setTransactionTimeout(Duration transactionTimeout) {
        this.transactionTimeout = transactionTimeout;
    }

    public Duration getLoginDeliveryConfirmationTtl() {
        return loginDeliveryConfirmationTtl;
    }

    public void setLoginDeliveryConfirmationTtl(Duration loginDeliveryConfirmationTtl) {
        this.loginDeliveryConfirmationTtl = loginDeliveryConfirmationTtl;
    }

    public Duration getOrphanReconciliationPollDelay() {
        return orphanReconciliationPollDelay;
    }

    public void setOrphanReconciliationPollDelay(Duration orphanReconciliationPollDelay) {
        this.orphanReconciliationPollDelay = orphanReconciliationPollDelay;
    }

    public int getOrphanReconciliationBatchSize() {
        return orphanReconciliationBatchSize;
    }

    public void setOrphanReconciliationBatchSize(int orphanReconciliationBatchSize) {
        this.orphanReconciliationBatchSize = orphanReconciliationBatchSize;
    }
}
