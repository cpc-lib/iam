package cc.ivera.iam.sharing.infrastructure.persistence;

import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareScopeType;
import cc.ivera.iam.sharing.domain.model.ShareStatus;
import cc.ivera.iam.sharing.domain.model.ShareTargetType;
import cc.ivera.iam.sharing.infrastructure.persistence.mapper.SharingPersistenceMapper;
import cc.ivera.iam.sharing.infrastructure.persistence.row.ShareRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcShareRepository implements ShareRepository {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};

    private final SharingPersistenceMapper mapper;

    public JdbcShareRepository(SharingPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public Share save(Share share) {
        int updated = mapper.insertShare(
                share.id(),
                share.tenantId(),
                share.resourceId(),
                share.resourceInstanceKey(),
                share.targetType().name(),
                share.targetId(),
                share.creatorUserId(),
                share.parentShareId(),
                share.rootShareId(),
                share.shareDepth(),
                share.status().name(),
                share.startTime(),
                share.expireTime(),
                share.canReshare(),
                share.activeSlot(),
                share.revokeReason(),
                share.revokedBy(),
                share.revokedAt(),
                share.version(),
                share.createdAt(),
                share.updatedAt(),
                share.scopeType().name(),
                share.folderPath(),
                serializeCollectionIds(share.collectionResourceIds()));
        if (updated != 1) {
            throw new IllegalStateException("share insert did not affect exactly one row");
        }
        return share;
    }

    @Override
    public Optional<Share> findById(long tenantId, long shareId) {
        ShareRow row = mapper.findShareById(tenantId, shareId);
        return row == null ? Optional.empty() : Optional.of(toDomain(row));
    }

    @Override
    public List<Share> listForSubject(long tenantId, long subjectId) {
        List<ShareRow> rows = mapper.findSharesForSubject(tenantId, subjectId);
        return rows == null ? List.of() : rows.stream().map(JdbcShareRepository::toDomain).toList();
    }

    @Override
    public Optional<Share> findByIdForUpdate(long tenantId, long shareId) {
        ShareRow row = mapper.findShareByIdForUpdate(tenantId, shareId);
        return row == null ? Optional.empty() : Optional.of(toDomain(row));
    }

    @Override
    public List<Share> findActiveChildrenForUpdate(long tenantId, long parentShareId) {
        List<ShareRow> rows =
                mapper.findActiveChildrenByParentIdForUpdate(tenantId, parentShareId);
        return rows == null ? List.of() : rows.stream().map(JdbcShareRepository::toDomain).toList();
    }

    @Override
    public List<Share> findDueExpiringSharesForUpdate(Instant now, int batchSize) {
        int safeBatch = Math.max(1, Math.min(batchSize, 1000));
        List<ShareRow> rows = mapper.findDueExpiringSharesForUpdate(now, safeBatch);
        return rows == null ? List.of() : rows.stream().map(JdbcShareRepository::toDomain).toList();
    }

    @Override
    public boolean markExpired(long tenantId, long shareId, long expectedVersion, Instant now) {
        return mapper.markShareExpired(tenantId, shareId, expectedVersion, now) == 1;
    }

    private static Share toDomain(ShareRow row) {
        return new Share(
                row.id(),
                row.tenantId(),
                row.resourceId(),
                row.resourceInstanceKey(),
                ShareTargetType.valueOf(row.targetType()),
                row.targetId(),
                row.creatorUserId(),
                row.parentShareId(),
                row.rootShareId(),
                row.shareDepth(),
                ShareStatus.valueOf(row.status()),
                row.startTime(),
                row.expireTime(),
                row.canReshare(),
                row.activeSlot(),
                row.revokeReason(),
                row.revokedBy(),
                row.revokedAt(),
                row.version(),
                row.createdAt(),
                row.updatedAt(),
                parseScopeType(row.scopeType()),
                row.folderPath(),
                parseCollectionIds(row.collectionResourceIdsJson()));
    }

    @Override
    public void revoke(long tenantId, long shareId, ShareStatus status, String reason,
                       long expectedVersion) {
        revoke(tenantId, shareId, status, reason, expectedVersion, null);
    }

    @Override
    public void revoke(long tenantId, long shareId, ShareStatus status, String reason,
                       long expectedVersion, Long revokedBy) {
        Instant now = Instant.now();
        int updated = mapper.revokeShare(
                tenantId, shareId, status.name(), reason, revokedBy, expectedVersion, now);
        if (updated != 1) {
            throw new IllegalStateException("share revoke conflict");
        }
    }

    @Override
    public int expireDueShares(Instant now, int batchSize) {
        int safeBatch = Math.max(1, Math.min(batchSize, 1000));
        return mapper.expireDueShares(now, safeBatch);
    }

    private static String serializeCollectionIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        List<String> cleaned = ids.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(cleaned);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("failed to serialize collectionResourceIds", ex);
        }
    }

    private static ShareScopeType parseScopeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return ShareScopeType.INSTANCE;
        }
        try {
            return ShareScopeType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return ShareScopeType.INSTANCE;
        }
    }

    private static List<String> parseCollectionIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = JSON.readValue(json.trim(), STRING_LIST);
            return parsed == null ? List.of() : parsed.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
