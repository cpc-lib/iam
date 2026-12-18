package cc.ivera.iam.authorization.infrastructure.persistence.mapper;

import cc.ivera.iam.authorization.infrastructure.persistence.row.AccessCertificationCampaignRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.AccessCertificationItemRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.ActiveRolePermissionSnapshotRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface AccessCertificationMapper {

    int insertCampaign(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("campaignName") String campaignName,
            @Param("description") String description,
            @Param("status") String status,
            @Param("dueAt") Instant dueAt,
            @Param("createdBy") long createdBy,
            @Param("now") Instant now);

    List<ActiveRolePermissionSnapshotRow> selectActiveRolePermissionsForSnapshot(@Param("tenantId") long tenantId);

    int insertItem(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("campaignId") long campaignId,
            @Param("roleId") long roleId,
            @Param("permissionId") long permissionId,
            @Param("resourceCode") String resourceCode,
            @Param("operationCode") String operationCode,
            @Param("now") Instant now);

    List<AccessCertificationCampaignRow> selectCampaignsByTenant(@Param("tenantId") long tenantId);

    AccessCertificationCampaignRow selectCampaignById(
            @Param("tenantId") long tenantId,
            @Param("campaignId") long campaignId);

    List<AccessCertificationItemRow> selectItemsByCampaign(
            @Param("tenantId") long tenantId,
            @Param("campaignId") long campaignId);

    AccessCertificationItemRow selectItemById(
            @Param("tenantId") long tenantId,
            @Param("campaignId") long campaignId,
            @Param("itemId") long itemId);

    int updateItemDecision(
            @Param("tenantId") long tenantId,
            @Param("campaignId") long campaignId,
            @Param("itemId") long itemId,
            @Param("decision") String decision,
            @Param("reviewerId") long reviewerId,
            @Param("reviewComment") String reviewComment,
            @Param("expectedVersion") long expectedVersion,
            @Param("reviewedAt") Instant reviewedAt);

    int revokeSingleRolePermission(
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId,
            @Param("permissionId") long permissionId,
            @Param("now") Instant now);

    int closeCampaign(
            @Param("tenantId") long tenantId,
            @Param("campaignId") long campaignId,
            @Param("closedBy") long closedBy,
            @Param("expectedVersion") long expectedVersion,
            @Param("closedAt") Instant closedAt);
}
