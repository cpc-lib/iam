package cc.ivera.iam.audit.infrastructure.mq;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Dead-letter console settings. {@code queues} drives both the archive listener and the
 * DLQ depth metric, so every dead-letter queue that should be inspectable must be listed
 * here (Fail-Closed: an unlisted queue keeps its messages invisible to operators).
 */
@ConfigurationProperties(prefix = "iam.mq.dead-letter")
public class DeadLetterProperties {

    private boolean enabled = true;
    private List<String> queues = new ArrayList<>();
    private Duration depthPollInterval = Duration.ofSeconds(30);
    private int depthAlertThreshold = 100;
    private int retentionDays = 30;
    private int cleanupBatchSize = 200;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getQueues() {
        return queues;
    }

    public void setQueues(List<String> queues) {
        this.queues = queues == null ? new ArrayList<>() : queues;
    }

    public Duration getDepthPollInterval() {
        return depthPollInterval;
    }

    public void setDepthPollInterval(Duration depthPollInterval) {
        this.depthPollInterval = depthPollInterval;
    }

    public int getDepthAlertThreshold() {
        return depthAlertThreshold;
    }

    public void setDepthAlertThreshold(int depthAlertThreshold) {
        this.depthAlertThreshold = depthAlertThreshold;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }

    public int getCleanupBatchSize() {
        return cleanupBatchSize;
    }

    public void setCleanupBatchSize(int cleanupBatchSize) {
        this.cleanupBatchSize = cleanupBatchSize;
    }
}
