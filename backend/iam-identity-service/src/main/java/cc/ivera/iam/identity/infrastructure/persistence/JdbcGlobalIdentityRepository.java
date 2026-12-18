package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.GlobalIdentityRepository;
import cc.ivera.iam.identity.domain.model.GlobalPerson;
import cc.ivera.iam.identity.domain.model.OffboardingHandoverTask;
import cc.ivera.iam.identity.domain.model.UserTenantMembership;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.GlobalIdentityMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.GlobalPersonRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.OffboardingHandoverTaskRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.UserTenantMembershipRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcGlobalIdentityRepository implements GlobalIdentityRepository {

    private final GlobalIdentityMapper mapper;

    public JdbcGlobalIdentityRepository(GlobalIdentityMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<GlobalPerson> findPersonByEmail(String email) {
        return Optional.ofNullable(mapper.findPersonByEmail(email)).map(JdbcGlobalIdentityRepository::toPerson);
    }

    @Override
    public Optional<GlobalPerson> findPersonByPhone(String phone) {
        return Optional.ofNullable(mapper.findPersonByPhone(phone)).map(JdbcGlobalIdentityRepository::toPerson);
    }

    @Override
    public Optional<GlobalPerson> findPersonById(long personId) {
        return Optional.ofNullable(mapper.findPersonById(personId)).map(JdbcGlobalIdentityRepository::toPerson);
    }

    @Override
    public void insertPerson(GlobalPerson person) {
        mapper.insertPerson(
                person.id(),
                person.primaryEmail(),
                person.primaryPhone(),
                person.fullName(),
                person.status(),
                person.createdAt(),
                person.updatedAt());
    }

    @Override
    public Optional<UserTenantMembership> findMembershipByTenantAndUser(long tenantId, long userId) {
        return Optional.ofNullable(mapper.findMembershipByTenantAndUser(tenantId, userId))
                .map(JdbcGlobalIdentityRepository::toMembership);
    }

    @Override
    public List<UserTenantMembership> listMembershipsByPersonId(long personId) {
        return mapper.listMembershipsByPersonId(personId).stream()
                .map(JdbcGlobalIdentityRepository::toMembership)
                .toList();
    }

    @Override
    public void insertMembership(UserTenantMembership membership) {
        mapper.insertMembership(
                membership.id(),
                membership.personId(),
                membership.tenantId(),
                membership.userId(),
                membership.membershipRole(),
                membership.status(),
                membership.isDefault(),
                membership.createdAt(),
                membership.updatedAt());
    }

    @Override
    public void insertHandoverTask(OffboardingHandoverTask task) {
        mapper.insertHandoverTask(
                task.id(),
                task.tenantId(),
                task.departingUserId(),
                task.successorUserId(),
                task.handoverDomain(),
                task.status(),
                task.notes(),
                task.createdBy(),
                task.createdAt(),
                task.updatedAt());
    }

    @Override
    public List<OffboardingHandoverTask> listHandoverTasks(long tenantId, long departingUserId) {
        return mapper.listHandoverTasks(tenantId, departingUserId).stream()
                .map(JdbcGlobalIdentityRepository::toHandover)
                .toList();
    }

    @Override
    public boolean resolveHandoverTask(
            long tenantId,
            long taskId,
            String status,
            String notes,
            Long completedBy,
            Instant completedAt) {
        return mapper.resolveHandoverTask(tenantId, taskId, status, notes, completedBy, completedAt) > 0;
    }

    private static GlobalPerson toPerson(GlobalPersonRow row) {
        return new GlobalPerson(
                row.id(), row.primaryEmail(), row.primaryPhone(), row.fullName(),
                row.status(), row.createdAt(), row.updatedAt());
    }

    private static UserTenantMembership toMembership(UserTenantMembershipRow row) {
        return new UserTenantMembership(
                row.id(), row.personId(), row.tenantId(), row.userId(),
                row.membershipRole(), row.status(), row.isDefault(), row.createdAt(), row.updatedAt());
    }

    private static OffboardingHandoverTask toHandover(OffboardingHandoverTaskRow row) {
        return new OffboardingHandoverTask(
                row.id(), row.tenantId(), row.departingUserId(), row.successorUserId(),
                row.handoverDomain(), row.status(), row.notes(), row.createdBy(),
                row.completedBy(), row.completedAt(), row.createdAt(), row.updatedAt());
    }
}
