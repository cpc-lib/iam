package cc.ivera.iam.identity.infrastructure.persistence.mapper;

import cc.ivera.iam.identity.infrastructure.persistence.row.GlobalPersonRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.OffboardingHandoverTaskRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.UserTenantMembershipRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface GlobalIdentityMapper {

    GlobalPersonRow findPersonByEmail(@Param("email") String email);

    GlobalPersonRow findPersonByPhone(@Param("phone") String phone);

    GlobalPersonRow findPersonById(@Param("personId") long personId);

    int insertPerson(
            @Param("id") long id,
            @Param("primaryEmail") String primaryEmail,
            @Param("primaryPhone") String primaryPhone,
            @Param("fullName") String fullName,
            @Param("status") String status,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    UserTenantMembershipRow findMembershipByTenantAndUser(
            @Param("tenantId") long tenantId,
            @Param("userId") long userId);

    List<UserTenantMembershipRow> listMembershipsByPersonId(@Param("personId") long personId);

    int insertMembership(
            @Param("id") long id,
            @Param("personId") long personId,
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("membershipRole") String membershipRole,
            @Param("status") String status,
            @Param("isDefault") boolean isDefault,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    int insertHandoverTask(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("departingUserId") long departingUserId,
            @Param("successorUserId") Long successorUserId,
            @Param("handoverDomain") String handoverDomain,
            @Param("status") String status,
            @Param("notes") String notes,
            @Param("createdBy") Long createdBy,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    List<OffboardingHandoverTaskRow> listHandoverTasks(
            @Param("tenantId") long tenantId,
            @Param("departingUserId") long departingUserId);

    int resolveHandoverTask(
            @Param("tenantId") long tenantId,
            @Param("taskId") long taskId,
            @Param("status") String status,
            @Param("notes") String notes,
            @Param("completedBy") Long completedBy,
            @Param("completedAt") Instant completedAt);
}
