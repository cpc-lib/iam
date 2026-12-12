package cc.ivera.iam.sharing.application.port.out;

import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ShareRepository {

    Share save(Share share);

    Optional<Share> findById(long tenantId, long shareId);

    default Optional<Share> findByIdForUpdate(long tenantId, long shareId) {
        return findById(tenantId, shareId);
    }

    default List<Share> findActiveChildrenForUpdate(long tenantId, long parentShareId) {
        return List.of();
    }

    default List<Share> findDueExpiringSharesForUpdate(Instant now, int batchSize) {
        return List.of();
    }

    default boolean markExpired(long tenantId, long shareId, long expectedVersion, Instant now) {
        return false;
    }

    void revoke(long tenantId, long shareId, ShareStatus status, String reason, long expectedVersion);

    default void revoke(
            long tenantId,
            long shareId,
            ShareStatus status,
            String reason,
            long expectedVersion,
            Long revokedBy) {
        revoke(tenantId, shareId, status, reason, expectedVersion);
    }

    default int expireDueShares(Instant now, int batchSize) {
        return 0;
    }
}
