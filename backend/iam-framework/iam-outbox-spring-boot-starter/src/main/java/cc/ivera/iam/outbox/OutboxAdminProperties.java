package cc.ivera.iam.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Operator console settings for the Outbox dead-letter endpoint.
 *
 * <p>{@code maxManualReplays} is a circuit breaker, not a retry policy: replaying a dead
 * event without fixing the root cause only burns another relay attempt cycle, so after a
 * small number of human replays the endpoint refuses further attempts until the cause is
 * corrected (Fail-Closed).</p>
 *
 * <p>When the cause <em>is</em> corrected but the budget is already spent, an operator with
 * the stronger {@code outbox-event:grant-budget} permission may add budget explicitly via
 * {@code POST .../{id}/budget-grant} instead of asking a DBA to reset the counter by hand.
 * That path stays bounded by {@link #getMaxGrantPerRequest()} (per call) and
 * {@link #getMaxTotalGrantedBudget()} (per event, lifetime).</p>
 */
@ConfigurationProperties(prefix = "iam.outbox.admin")
public class OutboxAdminProperties {

    private int maxManualReplays = 3;

    private int maxGrantPerRequest = 5;

    private int maxTotalGrantedBudget = 20;

    public int getMaxManualReplays() {
        return maxManualReplays;
    }

    public void setMaxManualReplays(int maxManualReplays) {
        this.maxManualReplays = maxManualReplays;
    }

    public int getMaxGrantPerRequest() {
        return maxGrantPerRequest;
    }

    public void setMaxGrantPerRequest(int maxGrantPerRequest) {
        this.maxGrantPerRequest = maxGrantPerRequest;
    }

    public int getMaxTotalGrantedBudget() {
        return maxTotalGrantedBudget;
    }

    public void setMaxTotalGrantedBudget(int maxTotalGrantedBudget) {
        this.maxTotalGrantedBudget = maxTotalGrantedBudget;
    }
}
