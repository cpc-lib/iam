package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.GlobalIdentityRepository;
import cc.ivera.iam.identity.domain.model.GlobalPerson;
import cc.ivera.iam.identity.domain.model.OffboardingHandoverTask;
import cc.ivera.iam.identity.domain.model.UserTenantMembership;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Manages global natural person identities, cross-tenant memberships, and cross-service
 * JML offboarding handover checklists (DEF-173 ①).
 */
public class ManageGlobalMembershipUseCase {

    private final GlobalIdentityRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageGlobalMembershipUseCase(
            GlobalIdentityRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.repository = Objects.requireNonNull(repository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = auditEventRecorder;
    }

    public UserTenantMembership linkUserToGlobalPerson(
            long tenantId,
            long userId,
            String fullName,
            String primaryEmail,
            String primaryPhone,
            String membershipRole,
            boolean isDefault,
            Long actorId) {
        return linkUserToGlobalPerson(
                tenantId, userId, fullName, primaryEmail, primaryPhone, membershipRole, isDefault, actorId, false);
    }

    /**
     * DEF-188 Fail-Closed: linking a tenant user to an existing {@link GlobalPerson} that already
     * holds memberships in OTHER tenants is forbidden unless {@code crossTenantAllowed} is true
     * (platform super-admin authority or verified natural-person proof of ownership).
     */
    public UserTenantMembership linkUserToGlobalPerson(
            long tenantId,
            long userId,
            String fullName,
            String primaryEmail,
            String primaryPhone,
            String membershipRole,
            boolean isDefault,
            Long actorId,
            boolean crossTenantAllowed) {
        Optional<UserTenantMembership> existingMembership =
                repository.findMembershipByTenantAndUser(tenantId, userId);
        if (existingMembership.isPresent()) {
            return existingMembership.get();
        }
        String email = primaryEmail == null || primaryEmail.isBlank() ? null : primaryEmail.trim().toLowerCase();
        String phone = primaryPhone == null || primaryPhone.isBlank() ? null : primaryPhone.trim();
        Instant now = clock.instant();

        GlobalPerson person = null;
        if (email != null) {
            person = repository.findPersonByEmail(email).orElse(null);
        }
        if (person == null && phone != null) {
            person = repository.findPersonByPhone(phone).orElse(null);
        }
        if (person != null && !crossTenantAllowed) {
            boolean belongsToOtherTenant = repository.listMembershipsByPersonId(person.id()).stream()
                    .anyMatch(m -> m.tenantId() != tenantId);
            if (belongsToOtherTenant) {
                throw new SecurityException(
                        "IAM_CROSS_TENANT_IDENTITY_LINK_FORBIDDEN: cross-tenant global person linking requires platform authority");
            }
        }
        if (person == null) {
            person = new GlobalPerson(
                    idGenerator.nextId(),
                    email,
                    phone,
                    fullName == null || fullName.isBlank() ? "User-" + userId : fullName.trim(),
                    "ACTIVE",
                    now,
                    now);
            repository.insertPerson(person);
        }

        UserTenantMembership membership = new UserTenantMembership(
                idGenerator.nextId(),
                person.id(),
                tenantId,
                userId,
                membershipRole,
                "ACTIVE",
                isDefault,
                now,
                now);
        repository.insertMembership(membership);
        recordAudit(tenantId, actorId, "GLOBAL_MEMBERSHIP_LINK", "USER", userId,
                Map.of("personId", String.valueOf(person.id()), "role", membership.membershipRole()));
        return membership;
    }

    public List<UserTenantMembership> listMyMemberships(long tenantId, long userId) {
        Optional<UserTenantMembership> current = repository.findMembershipByTenantAndUser(tenantId, userId);
        if (current.isEmpty()) {
            return List.of();
        }
        return repository.listMembershipsByPersonId(current.get().personId()).stream()
                .filter(m -> "ACTIVE".equals(m.status()))
                .toList();
    }

    public List<OffboardingHandoverTask> initiateOffboardingHandover(
            long tenantId,
            long departingUserId,
            Long successorUserId,
            String notes,
            Long actorId) {
        if (successorUserId != null && successorUserId == departingUserId) {
            throw new IllegalArgumentException("successorUserId cannot equal departingUserId");
        }
        List<OffboardingHandoverTask> existing = repository.listHandoverTasks(tenantId, departingUserId);
        if (!existing.isEmpty()) {
            return existing;
        }
        Instant now = clock.instant();
        List<OffboardingHandoverTask> created = new ArrayList<>();
        for (String domain : OffboardingHandoverTask.STANDARD_DOMAINS) {
            OffboardingHandoverTask task = new OffboardingHandoverTask(
                    idGenerator.nextId(),
                    tenantId,
                    departingUserId,
                    successorUserId,
                    domain,
                    "PENDING",
                    notes == null || notes.isBlank() ? null : notes.trim(),
                    actorId,
                    null,
                    null,
                    now,
                    now);
            repository.insertHandoverTask(task);
            created.add(task);
        }
        recordAudit(tenantId, actorId, "OFFBOARDING_HANDOVER_INIT", "USER", departingUserId,
                Map.of("taskCount", created.size(),
                        "successorUserId", successorUserId == null ? "" : String.valueOf(successorUserId)));
        return created;
    }

    public List<OffboardingHandoverTask> listHandoverTasks(long tenantId, long departingUserId) {
        return repository.listHandoverTasks(tenantId, departingUserId);
    }

    public boolean resolveHandoverTask(
            long tenantId,
            long taskId,
            String status,
            String notes,
            Long actorId) {
        String normalizedStatus = status == null ? "" : status.trim().toUpperCase();
        if (!OffboardingHandoverTask.TERMINAL_STATUSES.contains(normalizedStatus)) {
            throw new IllegalArgumentException("status must be COMPLETED or WAIVED");
        }
        boolean resolved = repository.resolveHandoverTask(
                tenantId,
                taskId,
                normalizedStatus,
                notes == null || notes.isBlank() ? null : notes.trim(),
                actorId,
                clock.instant());
        if (resolved) {
            recordAudit(tenantId, actorId, "OFFBOARDING_HANDOVER_RESOLVE", "OFFBOARDING_HANDOVER", taskId,
                    Map.of("status", normalizedStatus));
        }
        return resolved;
    }

    private void recordAudit(
            long tenantId,
            Long actorId,
            String action,
            String resourceType,
            long resourceId,
            Map<String, Object> detail) {
        if (auditEventRecorder == null) {
            return;
        }
        auditEventRecorder.record(new AuditEvent(
                tenantId,
                actorId != null && actorId > 0 ? actorId : 0L,
                action,
                resourceType,
                resourceId,
                detail,
                null,
                clock.instant()));
    }
}
