package cc.ivera.iam.organization.application.port.out;

import cc.ivera.iam.organization.domain.model.DepartmentMember;

import java.util.List;

/**
 * Outbound port for querying department members from {@code iam-identity-service}
 * instead of directly querying {@code iam_user} across microservice database boundaries (DEF-004).
 */
public interface DepartmentMemberDirectoryPort {

    List<DepartmentMember> findMembers(long tenantId, long departmentId);

    default List<DepartmentMember> findMembers(long tenantId, long departmentId, boolean includeSecondary) {
        return findMembers(tenantId, departmentId);
    }

    int countMembers(long tenantId, long departmentId);

    default int countPositionAssignments(long tenantId, long positionId) {
        return 0;
    }
}
