package cc.ivera.iam.identity.infrastructure.worker;

import cc.ivera.iam.identity.application.service.RetryPendingTenantSessionRevocationsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Objects;

/**
 * Background retrier for whole-tenant session revocation (DEF-155). Revocation is idempotent
 * on the auth side, so running this on every replica is safe.
 */
public final class ScheduledTenantSessionRevocationRetrier {

    private static final Logger log = LoggerFactory.getLogger(ScheduledTenantSessionRevocationRetrier.class);

    private final RetryPendingTenantSessionRevocationsUseCase useCase;
    private final int batchSize;

    public ScheduledTenantSessionRevocationRetrier(
            RetryPendingTenantSessionRevocationsUseCase useCase, int batchSize) {
        this.useCase = Objects.requireNonNull(useCase, "useCase must not be null");
        this.batchSize = batchSize;
    }

    @Scheduled(
            fixedDelayString = "${iam.identity.tenant-revocation.poll-interval:5m}",
            initialDelayString = "${iam.identity.tenant-revocation.poll-interval:5m}")
    public void poll() {
        try {
            int revoked = useCase.retryPending(batchSize);
            if (revoked > 0) {
                log.info("tenant session revocation retry completed for {} tenant(s)", revoked);
            }
        } catch (RuntimeException ex) {
            log.error("scheduled tenant session revocation retry tick failed", ex);
        }
    }
}
