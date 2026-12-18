package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.GlobalPerson;
import cc.ivera.iam.identity.domain.model.OffboardingHandoverTask;
import cc.ivera.iam.identity.domain.model.UserTenantMembership;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface GlobalIdentityRepository {

    Optional<GlobalPerson> findPersonByEmail(String email);

    Optional<GlobalPerson> findPersonByPhone(String phone);

    Optional<GlobalPerson> findPersonById(long personId);

    void insertPerson(GlobalPerson person);

    Optional<UserTenantMembership> findMembershipByTenantAndUser(long tenantId, long userId);

    List<UserTenantMembership> listMembershipsByPersonId(long personId);

    void insertMembership(UserTenantMembership membership);

    void insertHandoverTask(OffboardingHandoverTask task);

    List<OffboardingHandoverTask> listHandoverTasks(long tenantId, long departingUserId);

    boolean resolveHandoverTask(
            long tenantId,
            long taskId,
            String status,
            String notes,
            Long completedBy,
            Instant completedAt);
}
