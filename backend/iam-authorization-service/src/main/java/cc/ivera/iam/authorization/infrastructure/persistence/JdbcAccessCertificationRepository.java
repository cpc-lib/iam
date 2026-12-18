package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.application.port.out.AccessCertificationRepository;
import cc.ivera.iam.authorization.domain.model.AccessCertificationCampaign;
import cc.ivera.iam.authorization.domain.model.AccessCertificationItem;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AccessCertificationMapper;
import cc.ivera.iam.authorization.infrastructure.persistence.row.AccessCertificationCampaignRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.AccessCertificationItemRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.ActiveRolePermissionSnapshotRow;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcAccessCertificationRepository implements AccessCertificationRepository {

    private final AccessCertificationMapper mapper;
    private final PositiveIdGenerator idGenerator;

    public JdbcAccessCertificationRepository(
            AccessCertificationMapper mapper,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Override
    public void insertCampaign(AccessCertificationCampaign c) {
        int inserted = mapper.insertCampaign(
                c.id(), c.tenantId(), c.campaignName(), c.description(),
                c.status(), c.dueAt(), c.createdBy(), c.createdAt());
        if (inserted != 1) {
            throw new IllegalStateException("access certification campaign insert failed");
        }
    }

    @Override
    public int snapshotActiveRolePermissionsToCampaign(long tenantId, long campaignId, Instant now) {
        List<ActiveRolePermissionSnapshotRow> grants = mapper.selectActiveRolePermissionsForSnapshot(tenantId);
        if (grants == null || grants.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (ActiveRolePermissionSnapshotRow g : grants) {
            mapper.insertItem(
                    idGenerator.nextId(), tenantId, campaignId,
                    g.roleId(), g.permissionId(), g.resourceCode(), g.operationCode(), now);
            count++;
        }
        return count;
    }

    @Override
    public List<AccessCertificationCampaign> listCampaigns(long tenantId) {
        return mapper.selectCampaignsByTenant(tenantId).stream()
                .map(JdbcAccessCertificationRepository::toCampaign)
                .toList();
    }

    @Override
    public Optional<AccessCertificationCampaign> findCampaignById(long tenantId, long campaignId) {
        return Optional.ofNullable(mapper.selectCampaignById(tenantId, campaignId))
                .map(JdbcAccessCertificationRepository::toCampaign);
    }

    @Override
    public List<AccessCertificationItem> listItems(long tenantId, long campaignId) {
        return mapper.selectItemsByCampaign(tenantId, campaignId).stream()
                .map(JdbcAccessCertificationRepository::toItem)
                .toList();
    }

    @Override
    public Optional<AccessCertificationItem> findItemById(long tenantId, long campaignId, long itemId) {
        return Optional.ofNullable(mapper.selectItemById(tenantId, campaignId, itemId))
                .map(JdbcAccessCertificationRepository::toItem);
    }

    @Override
    public boolean recordItemDecision(
            long tenantId,
            long campaignId,
            long itemId,
            String decision,
            long reviewerId,
            String reviewComment,
            long expectedVersion,
            Instant reviewedAt) {
        return mapper.updateItemDecision(
                tenantId, campaignId, itemId, decision, reviewerId, reviewComment, expectedVersion, reviewedAt) == 1;
    }

    @Override
    public int revokeSingleRolePermission(long tenantId, long roleId, long permissionId, Instant now) {
        return mapper.revokeSingleRolePermission(tenantId, roleId, permissionId, now);
    }

    @Override
    public boolean closeCampaign(long tenantId, long campaignId, long closedBy, long expectedVersion, Instant closedAt) {
        return mapper.closeCampaign(tenantId, campaignId, closedBy, expectedVersion, closedAt) == 1;
    }

    private static AccessCertificationCampaign toCampaign(AccessCertificationCampaignRow r) {
        return new AccessCertificationCampaign(
                r.id(), r.tenantId(), r.campaignName(), r.description(), r.status(),
                r.dueAt(), r.createdBy(), r.closedBy(), r.closedAt(), r.version(),
                r.createdAt(), r.updatedAt());
    }

    private static AccessCertificationItem toItem(AccessCertificationItemRow r) {
        return new AccessCertificationItem(
                r.id(), r.tenantId(), r.campaignId(), r.roleId(), r.permissionId(),
                r.resourceCode(), r.operationCode(), r.decision(), r.reviewerId(),
                r.reviewComment(), r.reviewedAt(), r.version(), r.createdAt(), r.updatedAt());
    }
}
