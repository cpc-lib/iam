package cc.ivera.iam.organization.infrastructure.persistence.mapper;

import cc.ivera.iam.organization.infrastructure.persistence.row.OrganizationRow;
import cc.ivera.iam.organization.infrastructure.persistence.row.PositionRow;
import cc.ivera.iam.organization.infrastructure.persistence.row.TeamMemberRoleRow;
import cc.ivera.iam.organization.infrastructure.persistence.row.TeamMemberRow;
import cc.ivera.iam.organization.infrastructure.persistence.row.TeamRoleRow;
import cc.ivera.iam.organization.infrastructure.persistence.row.TeamRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrganizationPersistenceMapper {

    int insertOrganization(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("orgCode") String orgCode,
            @Param("orgName") String orgName,
            @Param("parentId") Long parentId,
            @Param("leaderUserId") Long leaderUserId,
            @Param("materializedPath") String materializedPath,
            @Param("depth") int depth,
            @Param("status") String status,
            @Param("version") long version,
            @Param("now") Instant now);

    OrganizationRow findOrganizationById(
            @Param("tenantId") long tenantId,
            @Param("organizationId") long organizationId);

    OrganizationRow findOrganizationByCode(
            @Param("tenantId") long tenantId,
            @Param("orgCode") String orgCode);

    List<OrganizationRow> findAllOrganizations(
            @Param("tenantId") long tenantId);

    List<OrganizationRow> findOrganizationsByIds(
            @Param("tenantId") long tenantId,
            @Param("organizationIds") List<Long> organizationIds);

    int updateOrganization(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("orgCode") String orgCode,
            @Param("orgName") String orgName,
            @Param("parentId") Long parentId,
            @Param("leaderUserId") Long leaderUserId,
            @Param("materializedPath") String materializedPath,
            @Param("depth") int depth,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int updateOrganizationDescendantPaths(
            @Param("tenantId") long tenantId,
            @Param("organizationId") long organizationId,
            @Param("oldPathPrefix") String oldPathPrefix,
            @Param("newPathPrefix") String newPathPrefix,
            @Param("depthDelta") int depthDelta,
            @Param("now") Instant now);

    Integer findMaxDescendantOrganizationDepth(
            @Param("tenantId") long tenantId,
            @Param("pathPrefix") String pathPrefix);

    List<Long> findActiveTeamMemberUserIds(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId);

    int updateOrganizationStatus(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("status") String status,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int softDeleteOrganization(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int countChildOrganizations(
            @Param("tenantId") long tenantId,
            @Param("parentId") long parentId);

    int insertPosition(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("positionCode") String positionCode,
            @Param("positionName") String positionName,
            @Param("organizationId") Long organizationId,
            @Param("sortOrder") int sortOrder,
            @Param("description") String description,
            @Param("status") String status,
            @Param("version") long version,
            @Param("now") Instant now);

    PositionRow findPositionById(
            @Param("tenantId") long tenantId,
            @Param("positionId") long positionId);

    PositionRow findPositionByCode(
            @Param("tenantId") long tenantId,
            @Param("positionCode") String positionCode);

    List<PositionRow> listPositions(
            @Param("tenantId") long tenantId,
            @Param("organizationId") Long organizationId,
            @Param("status") String status,
            @Param("keyword") String keyword);

    int updatePosition(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("positionCode") String positionCode,
            @Param("positionName") String positionName,
            @Param("organizationId") Long organizationId,
            @Param("sortOrder") int sortOrder,
            @Param("description") String description,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int updatePositionStatus(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("status") String status,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int softDeletePosition(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int insertTeam(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("organizationId") long organizationId,
            @Param("parentTeamId") Long parentTeamId,
            @Param("teamCode") String teamCode,
            @Param("teamName") String teamName,
            @Param("materializedPath") String materializedPath,
            @Param("depth") int depth,
            @Param("status") String status,
            @Param("version") long version,
            @Param("now") Instant now);

    TeamRow findTeamById(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId);

    TeamRow findTeamByCode(
            @Param("tenantId") long tenantId,
            @Param("teamCode") String teamCode);

    List<TeamRow> listTeams(
            @Param("tenantId") long tenantId);

    int moveTeam(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("newParentTeamId") Long newParentTeamId,
            @Param("materializedPath") String materializedPath,
            @Param("depth") int depth,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int updateTeamDescendantPaths(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("oldPathPrefix") String oldPathPrefix,
            @Param("newPathPrefix") String newPathPrefix,
            @Param("depthDelta") int depthDelta,
            @Param("now") Instant now);

    int insertTeamMember(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("userId") long userId,
            @Param("joinedAt") Instant joinedAt,
            @Param("now") Instant now);

    TeamMemberRow findActiveTeamMember(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("userId") long userId);

    int removeTeamMember(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("userId") long userId,
            @Param("expectedVersion") long expectedVersion);

    int revokeTeamMemberRoles(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("userId") long userId);

    int insertTeamRole(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("roleCode") String roleCode,
            @Param("roleName") String roleName,
            @Param("description") String description,
            @Param("status") String status,
            @Param("now") Instant now);

    TeamRoleRow findTeamRoleById(
            @Param("tenantId") long tenantId,
            @Param("teamRoleId") long teamRoleId);

    TeamRoleRow findTeamRoleByCode(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("roleCode") String roleCode);

    List<TeamRoleRow> listTeamRolesByTeamId(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId);

    int insertTeamMemberRole(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("userId") long userId,
            @Param("teamRoleId") long teamRoleId,
            @Param("startTime") Instant startTime,
            @Param("expireTime") Instant expireTime,
            @Param("now") Instant now);

    TeamMemberRoleRow findActiveTeamMemberRole(
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("userId") long userId,
            @Param("teamRoleId") long teamRoleId);
}
