package cc.ivera.iam.identity;

import cc.ivera.iam.identity.application.port.out.GlobalIdentityRepository;
import cc.ivera.iam.identity.application.service.ManageGlobalMembershipUseCase;
import cc.ivera.iam.identity.domain.model.GlobalPerson;
import cc.ivera.iam.identity.domain.model.OffboardingHandoverTask;
import cc.ivera.iam.identity.domain.model.UserTenantMembership;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Round 12 regression tests for DEF-173 ① (Global Natural Person UserTenantMembership
 * and cross-service JML offboarding handover checklist).
 */
class Round12GlobalMembershipAndHandoverTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-16T14:00:00Z"), ZoneOffset.UTC);

    @Test
    void globalPersonLinksMultipleTenantsAndSupportsHandoverChecklist() {
        InMemoryGlobalRepo repo = new InMemoryGlobalRepo();
        AtomicLong seq = new AtomicLong(7000L);
        ManageGlobalMembershipUseCase useCase = new ManageGlobalMembershipUseCase(
                repo, seq::incrementAndGet, fixedClock, null);

        // Same natural person joins tenant 10002; ordinary tenant 10003 admin must be blocked (DEF-188)
        UserTenantMembership m1 = useCase.linkUserToGlobalPerson(
                10002L, 2001L, "张三", "zhangsan@corp.example", "13800138000", "ADMIN", true, 1001L);
        assertThrows(SecurityException.class, () -> useCase.linkUserToGlobalPerson(
                10003L, 3001L, "张三", "ZHANGSAN@corp.example", null, "MEMBER", false, 1001L));
        // Platform authority (crossTenantAllowed=true) is permitted to link across tenants
        UserTenantMembership m2 = useCase.linkUserToGlobalPerson(
                10003L, 3001L, "张三", "ZHANGSAN@corp.example", null, "MEMBER", false, 1001L, true);

        assertEquals(m1.personId(), m2.personId());
        List<UserTenantMembership> myMemberships = useCase.listMyMemberships(10002L, 2001L);
        assertEquals(2, myMemberships.size());

        // Cross-service JML offboarding handover checklist creates 4 standard domain tasks
        assertThrows(IllegalArgumentException.class, () ->
                useCase.initiateOffboardingHandover(10002L, 2001L, 2001L, "self", 1001L));

        List<OffboardingHandoverTask> tasks = useCase.initiateOffboardingHandover(
                10002L, 2001L, 2002L, "离职交接给李四", 1001L);
        assertEquals(4, tasks.size());
        assertEquals(OffboardingHandoverTask.STANDARD_DOMAINS,
                tasks.stream().map(OffboardingHandoverTask::handoverDomain).toList());

        // Idempotent re-init returns existing tasks without duplication
        assertEquals(4, useCase.initiateOffboardingHandover(10002L, 2001L, 2002L, "dup", 1001L).size());

        // Resolve first task and reject invalid status
        assertThrows(IllegalArgumentException.class, () ->
                useCase.resolveHandoverTask(10002L, tasks.get(0).id(), "INVALID", null, 1001L));
        assertTrue(useCase.resolveHandoverTask(10002L, tasks.get(0).id(), "COMPLETED", "已完成交接", 1001L));
        assertEquals("COMPLETED", useCase.listHandoverTasks(10002L, 2001L).get(0).status());
    }

    private static final class InMemoryGlobalRepo implements GlobalIdentityRepository {
        private final Map<Long, GlobalPerson> persons = new HashMap<>();
        private final List<UserTenantMembership> memberships = new ArrayList<>();
        private final List<OffboardingHandoverTask> tasks = new ArrayList<>();

        @Override
        public Optional<GlobalPerson> findPersonByEmail(String email) {
            return persons.values().stream()
                    .filter(p -> email != null && email.equals(p.primaryEmail()))
                    .findFirst();
        }

        @Override
        public Optional<GlobalPerson> findPersonByPhone(String phone) {
            return persons.values().stream()
                    .filter(p -> phone != null && phone.equals(p.primaryPhone()))
                    .findFirst();
        }

        @Override
        public Optional<GlobalPerson> findPersonById(long personId) {
            return Optional.ofNullable(persons.get(personId));
        }

        @Override
        public void insertPerson(GlobalPerson person) {
            persons.put(person.id(), person);
        }

        @Override
        public Optional<UserTenantMembership> findMembershipByTenantAndUser(long tenantId, long userId) {
            return memberships.stream()
                    .filter(m -> m.tenantId() == tenantId && m.userId() == userId)
                    .findFirst();
        }

        @Override
        public List<UserTenantMembership> listMembershipsByPersonId(long personId) {
            return memberships.stream().filter(m -> m.personId() == personId).toList();
        }

        @Override
        public void insertMembership(UserTenantMembership membership) {
            memberships.add(membership);
        }

        @Override
        public void insertHandoverTask(OffboardingHandoverTask task) {
            tasks.add(task);
        }

        @Override
        public List<OffboardingHandoverTask> listHandoverTasks(long tenantId, long departingUserId) {
            return tasks.stream()
                    .filter(t -> t.tenantId() == tenantId && t.departingUserId() == departingUserId)
                    .toList();
        }

        @Override
        public boolean resolveHandoverTask(
                long tenantId, long taskId, String status, String notes, Long completedBy, Instant completedAt) {
            for (int i = 0; i < tasks.size(); i++) {
                OffboardingHandoverTask t = tasks.get(i);
                if (t.tenantId() == tenantId && t.id() == taskId && "PENDING".equals(t.status())) {
                    tasks.set(i, new OffboardingHandoverTask(
                            t.id(), t.tenantId(), t.departingUserId(), t.successorUserId(),
                            t.handoverDomain(), status, notes != null ? notes : t.notes(),
                            t.createdBy(), completedBy, completedAt, t.createdAt(), completedAt));
                    return true;
                }
            }
            return false;
        }
    }
}
