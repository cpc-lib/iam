package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.sharing.application.port.out.ShareAclEventAppender;
import cc.ivera.iam.sharing.application.port.out.ShareAclRepository;
import cc.ivera.iam.sharing.application.port.out.ShareProjectionEpochStore;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.application.port.out.ShareRevocationSecurityCoordinator;
import cc.ivera.iam.sharing.domain.model.Share;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Transactionally expires due ACTIVE/WAITING shares and emits {@code share.acl.revoked}
 * outbox events + monotonic epoch advances so {@code iam-authorization-service} projections
 * converge without stale grants (DEF-124).
 */
public class ReconcileExpiredSharesUseCase {

    private final ShareRepository shareRepository;
    private final ShareAclRepository shareAclRepository;
    private final ShareProjectionEpochStore epochStore;
    private final ShareAclEventAppender eventAppender;
    private final ShareRevocationSecurityCoordinator revocationSecurityCoordinator;
    private final Clock clock;

    public ReconcileExpiredSharesUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            ShareProjectionEpochStore epochStore,
            ShareAclEventAppender eventAppender,
            ShareRevocationSecurityCoordinator revocationSecurityCoordinator,
            Clock clock) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.shareAclRepository = shareAclRepository;
        this.epochStore = epochStore;
        this.eventAppender = eventAppender;
        this.revocationSecurityCoordinator = revocationSecurityCoordinator;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Transactional(rollbackFor = Exception.class)
    public int reconcileBatch(int batchSize) {
        int safeBatch = Math.max(1, Math.min(batchSize, 500));
        Instant now = clock.instant();
        List<Share> dueShares = shareRepository.findDueExpiringSharesForUpdate(now, safeBatch);
        int expired = 0;
        for (Share share : dueShares) {
            if (!shareRepository.markExpired(share.tenantId(), share.id(), share.version(), now)) {
                continue;
            }
            expired++;
            if (shareAclRepository != null && epochStore != null) {
                List<Long> operationIds = shareAclRepository.findOperationIdsByShareId(share.tenantId(), share.id());
                long epoch = epochStore.nextEpoch(share.tenantId(), share.resourceId());
                if (eventAppender != null && operationIds != null && !operationIds.isEmpty()) {
                    eventAppender.appendRevoked(share, operationIds, epoch, now);
                }
                if (revocationSecurityCoordinator != null) {
                    revocationSecurityCoordinator.coordinateRevocation(share.tenantId(), share.resourceId(), epoch);
                }
            }
        }
        return expired;
    }
}
