package cc.ivera.iam.organization.infrastructure.persistence;

import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.organization.domain.model.DepartmentMember;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.organization.domain.model.OrganizationStatus;
import cc.ivera.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper;
import cc.ivera.iam.organization.infrastructure.persistence.row.OrganizationRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcOrganizationRepository implements OrganizationRepository {

    private final OrganizationPersistenceMapper mapper;
    private final DepartmentMemberDirectoryPort memberDirectoryPort;

    public JdbcOrganizationRepository(OrganizationPersistenceMapper mapper) {
        this(mapper, null);
    }

    public JdbcOrganizationRepository(
            OrganizationPersistenceMapper mapper,
            DepartmentMemberDirectoryPort memberDirectoryPort) {
        this.mapper = Objects.requireNonNull(mapper);
        this.memberDirectoryPort = memberDirectoryPort;
    }

    @Override
    public Organization save(Organization organization) {
        int updated = mapper.insertOrganization(
                organization.id(),
                organization.tenantId(),
                organization.orgCode(),
                organization.orgName(),
                organization.parentId(),
                organization.leaderUserId(),
                organization.materializedPath(),
                organization.depth(),
                organization.status().name(),
                organization.version(),
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("organization insert did not affect exactly one row");
        }
        return organization;
    }

    @Override
    public Optional<Organization> findById(long tenantId, long organizationId) {
        return Optional.ofNullable(mapper.findOrganizationById(tenantId, organizationId))
                .map(JdbcOrganizationRepository::toDomain);
    }

    @Override
    public Optional<Organization> findByCode(long tenantId, String orgCode) {
        return Optional.ofNullable(mapper.findOrganizationByCode(tenantId, orgCode))
                .map(JdbcOrganizationRepository::toDomain);
    }

    @Override
    public List<Organization> findAll(long tenantId) {
        return mapper.findAllOrganizations(tenantId).stream()
                .map(JdbcOrganizationRepository::toDomain)
                .toList();
    }

    @Override
    public List<Organization> findByIds(long tenantId, List<Long> organizationIds) {
        if (organizationIds == null || organizationIds.isEmpty()) {
            return List.of();
        }
        return mapper.findOrganizationsByIds(tenantId, organizationIds).stream()
                .map(JdbcOrganizationRepository::toDomain)
                .toList();
    }

    @Override
    public boolean update(
            long tenantId,
            long organizationId,
            String orgCode,
            String orgName,
            Long parentId,
            Long leaderUserId,
            String materializedPath,
            int depth,
            long expectedVersion) {
        int updated = mapper.updateOrganization(
                organizationId,
                tenantId,
                orgCode,
                orgName,
                parentId,
                leaderUserId,
                materializedPath,
                depth,
                expectedVersion,
                Instant.now());
        return updated == 1;
    }

    @Override
    public int updateDescendantPaths(
            long tenantId,
            long organizationId,
            String oldPathPrefix,
            String newPathPrefix,
            int depthDelta) {
        return mapper.updateOrganizationDescendantPaths(
                tenantId, organizationId, oldPathPrefix, newPathPrefix, depthDelta, Instant.now());
    }

    @Override
    public Integer findMaxDescendantDepth(long tenantId, String pathPrefix) {
        return mapper.findMaxDescendantOrganizationDepth(tenantId, pathPrefix);
    }

    @Override
    public List<Long> findActiveTeamMemberUserIds(long tenantId, long teamId) {
        return mapper.findActiveTeamMemberUserIds(tenantId, teamId);
    }

    @Override
    public boolean updateStatus(long tenantId, long organizationId, OrganizationStatus status, long expectedVersion) {
        int updated = mapper.updateOrganizationStatus(
                organizationId,
                tenantId,
                status.name(),
                expectedVersion,
                Instant.now());
        return updated == 1;
    }

    @Override
    public boolean delete(long tenantId, long organizationId, long expectedVersion) {
        int updated = mapper.softDeleteOrganization(
                organizationId,
                tenantId,
                expectedVersion,
                Instant.now());
        return updated == 1;
    }

    @Override
    public List<DepartmentMember> findMembers(long tenantId, long organizationId) {
        return findMembers(tenantId, organizationId, true);
    }

    @Override
    public List<DepartmentMember> findMembers(long tenantId, long organizationId, boolean includeSecondary) {
        if (memberDirectoryPort == null) {
            return List.of();
        }
        return memberDirectoryPort.findMembers(tenantId, organizationId, includeSecondary);
    }

    @Override
    public int countChildren(long tenantId, long parentId) {
        return mapper.countChildOrganizations(tenantId, parentId);
    }

    @Override
    public int countMembers(long tenantId, long organizationId) {
        if (memberDirectoryPort == null) {
            return 0;
        }
        return memberDirectoryPort.countMembers(tenantId, organizationId);
    }

    private static Organization toDomain(OrganizationRow row) {
        return new Organization(
                row.id(),
                row.tenantId(),
                row.orgCode(),
                row.orgName(),
                row.parentId(),
                row.leaderUserId(),
                row.materializedPath(),
                row.depth(),
                OrganizationStatus.valueOf(row.status()),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
