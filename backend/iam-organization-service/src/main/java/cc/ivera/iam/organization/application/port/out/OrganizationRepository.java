package cc.ivera.iam.organization.application.port.out;

import cc.ivera.iam.organization.domain.model.DepartmentMember;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.organization.domain.model.OrganizationStatus;

import java.util.List;
import java.util.Optional;

public interface OrganizationRepository {

    Organization save(Organization organization);

    Optional<Organization> findById(long tenantId, long organizationId);

    Optional<Organization> findByCode(long tenantId, String orgCode);

    List<Organization> findAll(long tenantId);

    List<Organization> findByIds(long tenantId, List<Long> organizationIds);

    default boolean update(
            long tenantId,
            long organizationId,
            String orgCode,
            String orgName,
            Long parentId,
            String materializedPath,
            int depth,
            long expectedVersion) {
        return update(tenantId, organizationId, orgCode, orgName, parentId, null, materializedPath, depth, expectedVersion);
    }

    boolean update(
            long tenantId,
            long organizationId,
            String orgCode,
            String orgName,
            Long parentId,
            Long leaderUserId,
            String materializedPath,
            int depth,
            long expectedVersion);

    default int updateDescendantPaths(
            long tenantId,
            long organizationId,
            String oldPathPrefix,
            String newPathPrefix,
            int depthDelta) {
        return 0;
    }

    default Integer findMaxDescendantDepth(long tenantId, String pathPrefix) {
        return null;
    }

    List<Long> findActiveTeamMemberUserIds(long tenantId, long teamId);

    boolean updateStatus(long tenantId, long organizationId, OrganizationStatus status, long expectedVersion);

    boolean delete(long tenantId, long organizationId, long expectedVersion);

    List<DepartmentMember> findMembers(long tenantId, long organizationId);

    default List<DepartmentMember> findMembers(long tenantId, long organizationId, boolean includeSecondary) {
        return findMembers(tenantId, organizationId);
    }

    int countChildren(long tenantId, long parentId);

    int countMembers(long tenantId, long organizationId);
}
