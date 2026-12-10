package com.enterprise.iam.organization.application.port.out;

import com.enterprise.iam.organization.domain.model.DepartmentMember;

import java.util.List;

/**
 * Outbound port for querying department members from {@code iam-identity-service}
 * instead of directly querying {@code iam_user} across microservice database boundaries (DEF-004).
 */
public interface DepartmentMemberDirectoryPort {

    List<DepartmentMember> findMembers(long tenantId, long departmentId);

    int countMembers(long tenantId, long departmentId);
}
