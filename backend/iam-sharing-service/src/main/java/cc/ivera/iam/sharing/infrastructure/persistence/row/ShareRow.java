package cc.ivera.iam.sharing.infrastructure.persistence.row;

import java.time.Instant;

public record ShareRow(
        long id,
        long tenantId,
        long resourceId,
        String resourceInstanceKey,
        String targetType,
        long targetId,
        long creatorUserId,
        Long parentShareId,
        long rootShareId,
        int shareDepth,
        String status,
        Instant startTime,
        Instant expireTime,
        boolean canReshare,
        Integer activeSlot,
        String revokeReason,
        Long revokedBy,
        Instant revokedAt,
        long version,
        Instant createdAt,
        Instant updatedAt,
        String scopeType,
        String folderPath,
        String collectionResourceIdsJson) {

    public ShareRow(
            long id,
            long tenantId,
            long resourceId,
            String resourceInstanceKey,
            String targetType,
            long targetId,
            long creatorUserId,
            Long parentShareId,
            long rootShareId,
            int shareDepth,
            String status,
            Instant startTime,
            Instant expireTime,
            boolean canReshare,
            Integer activeSlot,
            String revokeReason,
            Long revokedBy,
            Instant revokedAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this(id, tenantId, resourceId, resourceInstanceKey, targetType, targetId,
                creatorUserId, parentShareId, rootShareId, shareDepth, status,
                startTime, expireTime, canReshare, activeSlot, revokeReason,
                revokedBy, revokedAt, version, createdAt, updatedAt,
                "INSTANCE", null, null);
    }
}
