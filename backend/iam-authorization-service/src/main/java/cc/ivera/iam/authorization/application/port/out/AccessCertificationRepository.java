package cc.ivera.iam.authorization.application.port.out;

import cc.ivera.iam.authorization.domain.model.AccessCertificationCampaign;
import cc.ivera.iam.authorization.domain.model.AccessCertificationItem;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AccessCertificationRepository {

    void insertCampaign(AccessCertificationCampaign campaign);

    int snapshotActiveRolePermissionsToCampaign(long tenantId, long campaignId, Instant now);

    List<AccessCertificationCampaign> listCampaigns(long tenantId);

    Optional<AccessCertificationCampaign> findCampaignById(long tenantId, long campaignId);

    List<AccessCertificationItem> listItems(long tenantId, long campaignId);

    Optional<AccessCertificationItem> findItemById(long tenantId, long campaignId, long itemId);

    boolean recordItemDecision(
            long tenantId,
            long campaignId,
            long itemId,
            String decision,
            long reviewerId,
            String reviewComment,
            long expectedVersion,
            Instant reviewedAt);

    int revokeSingleRolePermission(long tenantId, long roleId, long permissionId, Instant now);

    boolean closeCampaign(long tenantId, long campaignId, long closedBy, long expectedVersion, Instant closedAt);
}
