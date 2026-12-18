package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;

/**
 * Retries whole-tenant session revocation for tenants that were disabled while
 * {@code iam-auth-service} was unavailable (DEF-155).
 *
 * <p>The intent is durable ({@code iam_tenant.session_revocation_status = 'PENDING'}), so a
 * background pass can complete it long after the operator request returned an error. Each
 * tenant is revoked independently: a single failure keeps that tenant PENDING instead of
 * aborting the batch.</p>
 */
public final class RetryPendingTenantSessionRevocationsUseCase {

    private static final Logger log = LoggerFactory.getLogger(RetryPendingTenantSessionRevocationsUseCase.class);

    private final TenantRepository tenantRepository;
    private final UserSessionRevocationPort sessionRevocationPort;

    public RetryPendingTenantSessionRevocationsUseCase(
            TenantRepository tenantRepository,
            UserSessionRevocationPort sessionRevocationPort) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository, "tenantRepository must not be null");
        this.sessionRevocationPort = Objects.requireNonNull(
                sessionRevocationPort, "sessionRevocationPort must not be null");
    }

    public int retryPending(int limit) {
        if (limit <= 0) {
            return 0;
        }
        List<Long> tenantIds = tenantRepository.findPendingSessionRevocationTenantIds(limit);
        int revoked = 0;
        for (Long tenantId : tenantIds) {
            if (tenantId == null) {
                continue;
            }
            try {
                sessionRevocationPort.revokeTenantSessions(tenantId);
                tenantRepository.markSessionRevocationCompleted(tenantId);
                revoked++;
            } catch (RuntimeException ex) {
                log.error("tenant session revocation retry failed for tenant {}; keeping PENDING", tenantId, ex);
            }
        }
        return revoked;
    }
}
