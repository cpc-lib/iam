package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.UserAssignmentInput;
import cc.ivera.iam.identity.application.port.out.OrganizationTargetValidationPort;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.AssignmentStatus;
import cc.ivera.iam.identity.domain.model.AssignmentType;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Manages user multi-department & multi-position assignments in {@code iam_user_department}
 * while enforcing SPEC §2.2 Fail-Closed invariants and maintaining Phase-1 mirror columns
 * on {@code iam_user} within the same single-shard local transaction.
 */
public class ManageUserAssignmentsUseCase {

    private final UserRepository userRepository;
    private final UserDepartmentRepository userDepartmentRepository;
    private final OrganizationTargetValidationPort organizationTargetValidationPort;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageUserAssignmentsUseCase(
            UserRepository userRepository,
            UserDepartmentRepository userDepartmentRepository,
            OrganizationTargetValidationPort organizationTargetValidationPort,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.userDepartmentRepository = Objects.requireNonNull(userDepartmentRepository, "userDepartmentRepository must not be null");
        this.organizationTargetValidationPort = organizationTargetValidationPort == null
                ? OrganizationTargetValidationPort.noop()
                : organizationTargetValidationPort;
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.auditEventRecorder = auditEventRecorder;
    }

    public List<UserDepartmentAssignment> listAssignments(long tenantId, long userId, boolean includeHistory) {
        requirePositiveIds(tenantId, userId);
        requireUser(tenantId, userId);
        return userDepartmentRepository.listByUser(tenantId, userId, includeHistory, clock.instant());
    }

    public Map<Long, List<UserDepartmentAssignment>> listActiveByUsers(long tenantId, List<Long> userIds) {
        if (tenantId <= 0 || userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UserDepartmentAssignment> rows = userDepartmentRepository.listActiveByUsers(
                tenantId, userIds, clock.instant());
        Map<Long, List<UserDepartmentAssignment>> grouped = new LinkedHashMap<>();
        for (UserDepartmentAssignment row : rows) {
            grouped.computeIfAbsent(row.userId(), ignored -> new ArrayList<>()).add(row);
        }
        return grouped;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<UserDepartmentAssignment> replaceAssignments(
            long tenantId,
            long userId,
            long expectedUserVersion,
            List<UserAssignmentInput> rawInputs,
            Long operatorId) {
        requirePositiveIds(tenantId, userId);
        User user = requireUser(tenantId, userId);
        if (user.version() != expectedUserVersion) {
            throw UserAssignmentException.conflict(
                    "IAM_OPTIMISTIC_LOCK_ERROR",
                    "user version mismatch");
        }
        Instant now = clock.instant();
        List<NormalizedAssignment> desired = validateAndNormalizeSet(tenantId, userId, rawInputs, now);
        applyDiff(tenantId, userId, desired, now);

        NormalizedAssignment primary = findPrimary(desired);
        boolean synced = userRepository.syncPrimaryDepartmentMirror(
                tenantId,
                userId,
                primary == null ? null : primary.departmentId(),
                primary == null ? null : primary.positionId(),
                expectedUserVersion);
        if (!synced) {
            throw UserAssignmentException.conflict(
                    "IAM_OPTIMISTIC_LOCK_ERROR",
                    "concurrent user update conflict");
        }

        recordAudit(tenantId, operatorId, "REPLACE_ASSIGNMENTS", userId, Map.of(
                "assignmentCount", desired.size(),
                "primaryDepartmentId", primary == null ? "" : Long.toUnsignedString(primary.departmentId())));

        return userDepartmentRepository.listByUser(tenantId, userId, false, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserDepartmentAssignment addAssignment(
            long tenantId,
            long userId,
            UserAssignmentInput input,
            Long operatorId) {
        requirePositiveIds(tenantId, userId);
        requireUser(tenantId, userId);
        if (input == null) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "assignment payload must not be null");
        }
        Instant now = clock.instant();
        NormalizedAssignment normalized = normalizeSingle(userId, input, now, 0);
        validateTargets(tenantId, List.of(normalized));

        List<UserDepartmentAssignment> active = userDepartmentRepository.listByUser(tenantId, userId, false, now);
        String desiredKey = assignmentKey(normalized.departmentId(), normalized.positionId());
        for (UserDepartmentAssignment existing : active) {
            if (assignmentKey(existing.departmentId(), existing.positionId()).equals(desiredKey)) {
                throw UserAssignmentException.conflict(
                        UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                        "active assignment already exists for this department and position");
            }
        }

        boolean hasActivePrimary = active.stream().anyMatch(UserDepartmentAssignment::primary);
        if (active.isEmpty() && normalized.assignmentType() != AssignmentType.PRIMARY) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_PRIMARY_REQUIRED,
                    "first active assignment must be PRIMARY");
        }
        if (hasActivePrimary && normalized.assignmentType() == AssignmentType.PRIMARY) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_PRIMARY_CONFLICT,
                    "user already has an active PRIMARY assignment; use set-primary or replace assignments");
        }

        UserDepartmentAssignment created = new UserDepartmentAssignment(
                idGenerator.nextId(),
                tenantId,
                userId,
                normalized.departmentId(),
                normalized.positionId(),
                normalized.assignmentType(),
                normalized.assignmentType() == AssignmentType.PRIMARY,
                normalized.reportingManagerId(),
                normalized.sortOrder(),
                AssignmentStatus.ACTIVE,
                normalized.effectiveFrom(),
                normalized.effectiveTo(),
                0L,
                now,
                now);
        userDepartmentRepository.insert(created, now);

        if (created.primary()) {
            userRepository.syncPrimaryDepartmentMirror(
                    tenantId, userId, created.departmentId(), created.positionId(), null);
        }

        recordAudit(tenantId, operatorId, "ADD_ASSIGNMENT", userId, Map.of(
                "assignmentId", Long.toUnsignedString(created.id()),
                "departmentId", Long.toUnsignedString(created.departmentId()),
                "assignmentType", created.assignmentType().name()));

        return created;
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeAssignment(long tenantId, long userId, long assignmentId, Long operatorId) {
        requirePositiveIds(tenantId, userId);
        if (assignmentId <= 0) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "assignmentId must be positive");
        }
        requireUser(tenantId, userId);
        UserDepartmentAssignment target = userDepartmentRepository.findById(tenantId, userId, assignmentId)
                .orElseThrow(() -> UserAssignmentException.notFound(
                        UserAssignmentException.CODE_ASSIGNMENT_NOT_FOUND,
                        "user assignment not found"));

        if (target.status() != AssignmentStatus.ACTIVE) {
            return;
        }

        Instant now = clock.instant();
        List<UserDepartmentAssignment> active = userDepartmentRepository.listByUser(tenantId, userId, false, now);
        if (target.primary()) {
            boolean hasOtherActive = active.stream().anyMatch(a -> a.id() != target.id());
            if (hasOtherActive) {
                throw UserAssignmentException.conflict(
                        UserAssignmentException.CODE_PRIMARY_CONFLICT,
                        "cannot revoke PRIMARY assignment while secondary or temporary assignments remain; switch primary first");
            }
        }

        boolean revoked = userDepartmentRepository.revoke(tenantId, userId, assignmentId, target.version(), now);
        if (!revoked) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                    "assignment was concurrently modified");
        }

        if (target.primary()) {
            userRepository.syncPrimaryDepartmentMirror(tenantId, userId, null, null, null);
        }

        recordAudit(tenantId, operatorId, "REMOVE_ASSIGNMENT", userId, Map.of(
                "assignmentId", Long.toUnsignedString(assignmentId),
                "departmentId", Long.toUnsignedString(target.departmentId())));
    }

    @Transactional(rollbackFor = Exception.class)
    public List<UserDepartmentAssignment> setPrimaryAssignment(
            long tenantId,
            long userId,
            long assignmentId,
            boolean revokePreviousPrimary,
            Long operatorId) {
        requirePositiveIds(tenantId, userId);
        if (assignmentId <= 0) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "assignmentId must be positive");
        }
        requireUser(tenantId, userId);
        Instant now = clock.instant();

        UserDepartmentAssignment target = userDepartmentRepository.findById(tenantId, userId, assignmentId)
                .orElseThrow(() -> UserAssignmentException.notFound(
                        UserAssignmentException.CODE_ASSIGNMENT_NOT_FOUND,
                        "user assignment not found"));

        if (!target.isEffectiveAt(now)) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                    "only an active and currently effective assignment can be promoted to PRIMARY");
        }

        if (target.primary()) {
            userRepository.syncPrimaryDepartmentMirror(
                    tenantId, userId, target.departmentId(), target.positionId(), null);
            return userDepartmentRepository.listByUser(tenantId, userId, false, now);
        }

        List<UserDepartmentAssignment> active = userDepartmentRepository.listByUser(tenantId, userId, false, now);
        for (UserDepartmentAssignment existing : active) {
            if (existing.primary() && existing.id() != target.id()) {
                boolean released = userDepartmentRepository.releasePrimarySlot(
                        tenantId, userId, existing.id(), revokePreviousPrimary, existing.version(), now);
                if (!released) {
                    throw UserAssignmentException.conflict(
                            UserAssignmentException.CODE_PRIMARY_CONFLICT,
                            "concurrent primary assignment modification");
                }
            }
        }

        boolean promoted = userDepartmentRepository.promoteToPrimary(
                tenantId, userId, target.id(), target.version(), now);
        if (!promoted) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_PRIMARY_CONFLICT,
                    "failed to promote assignment to PRIMARY");
        }

        userRepository.syncPrimaryDepartmentMirror(
                tenantId, userId, target.departmentId(), target.positionId(), null);

        recordAudit(tenantId, operatorId, "SET_PRIMARY_ASSIGNMENT", userId, Map.of(
                "assignmentId", Long.toUnsignedString(assignmentId),
                "departmentId", Long.toUnsignedString(target.departmentId()),
                "revokePreviousPrimary", revokePreviousPrimary));

        return userDepartmentRepository.listByUser(tenantId, userId, false, now);
    }

    /**
     * Resolves and validates assignments specified on {@code POST /admin/v1/users} or
     * {@code PUT /admin/v1/users/{userId}}, enforcing mutual exclusion between structured
     * {@code assignments[]} and Phase-1 legacy scalar fields ({@code departmentId}/{@code positionId}).
     */
    public static List<UserAssignmentInput> resolveMutualExclusiveInput(
            Long scalarDepartmentId,
            Long scalarPositionId,
            List<UserAssignmentInput> assignments) {
        boolean hasScalar = scalarDepartmentId != null || scalarPositionId != null;
        if (assignments != null && hasScalar) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "cannot specify both assignments[] and legacy scalar departmentId/positionId");
        }
        if (assignments != null) {
            return assignments;
        }
        if (scalarDepartmentId == null && scalarPositionId != null) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "positionId requires departmentId");
        }
        if (scalarDepartmentId != null) {
            return List.of(new UserAssignmentInput(scalarDepartmentId, scalarPositionId, AssignmentType.PRIMARY));
        }
        return null;
    }

    /**
     * Shared transaction helper used by {@link CreateUserUseCase} and {@link UpdateUserUseCase}.
     * Returns the resolved PRIMARY mirror {@code (departmentId, positionId)} pair (both null if empty).
     */
    public PrimaryMirror applyValidatedAssignments(
            long tenantId,
            long userId,
            List<UserAssignmentInput> rawInputs,
            Instant now) {
        List<NormalizedAssignment> desired = validateAndNormalizeSet(tenantId, userId, rawInputs, now);
        applyDiff(tenantId, userId, desired, now);
        NormalizedAssignment primary = findPrimary(desired);
        return primary == null
                ? new PrimaryMirror(null, null)
                : new PrimaryMirror(primary.departmentId(), primary.positionId());
    }

    /**
     * Validates assignment set and remote department/position targets without writing to DB.
     */
    public PrimaryMirror validateAssignmentsAndResolveMirror(
            long tenantId,
            long userId,
            List<UserAssignmentInput> rawInputs,
            Instant now) {
        List<NormalizedAssignment> desired = validateAndNormalizeSet(tenantId, userId, rawInputs, now);
        NormalizedAssignment primary = findPrimary(desired);
        return primary == null
                ? new PrimaryMirror(null, null)
                : new PrimaryMirror(primary.departmentId(), primary.positionId());
    }

    public record PrimaryMirror(Long departmentId, Long positionId) {
    }

    private List<NormalizedAssignment> validateAndNormalizeSet(
            long tenantId,
            long userId,
            List<UserAssignmentInput> rawInputs,
            Instant now) {
        if (rawInputs == null || rawInputs.isEmpty()) {
            return List.of();
        }
        List<NormalizedAssignment> normalizedList = new ArrayList<>(rawInputs.size());
        Set<String> seenKeys = new HashSet<>();
        int primaryCount = 0;

        for (int idx = 0; idx < rawInputs.size(); idx++) {
            UserAssignmentInput raw = rawInputs.get(idx);
            if (raw == null) {
                throw UserAssignmentException.badRequest(
                        UserAssignmentException.CODE_INVALID_REQUEST,
                        "assignments[" + idx + "] must not be null");
            }
            NormalizedAssignment item = normalizeSingle(userId, raw, now, idx);
            String key = assignmentKey(item.departmentId(), item.positionId());
            if (!seenKeys.add(key)) {
                throw UserAssignmentException.conflict(
                        UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                        "duplicate department/position assignment in request: departmentId=" + item.departmentId());
            }
            if (item.assignmentType() == AssignmentType.PRIMARY) {
                primaryCount++;
            }
            normalizedList.add(item);
        }

        if (primaryCount != 1) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_PRIMARY_REQUIRED,
                    "active assignments must include exactly one PRIMARY assignment");
        }

        validateTargets(tenantId, normalizedList);
        return normalizedList;
    }

    private NormalizedAssignment normalizeSingle(
            long userId,
            UserAssignmentInput input,
            Instant now,
            int defaultSortOrder) {
        if (input.departmentId() <= 0) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "departmentId must be positive");
        }
        if (input.positionId() != null && input.positionId() <= 0) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "positionId must be positive when present");
        }
        if (input.reportingManagerId() != null) {
            if (input.reportingManagerId() <= 0) {
                throw UserAssignmentException.badRequest(
                        UserAssignmentException.CODE_INVALID_REQUEST,
                        "reportingManagerId must be positive when present");
            }
            if (userId > 0 && input.reportingManagerId() == userId) {
                throw UserAssignmentException.badRequest(
                        UserAssignmentException.CODE_INVALID_REQUEST,
                        "reportingManagerId cannot be the user themselves");
            }
        }
        AssignmentType type = input.assignmentType() == null ? AssignmentType.SECONDARY : input.assignmentType();
        Instant effectiveFrom = input.effectiveFrom() == null ? now : input.effectiveFrom();
        Instant effectiveTo = input.effectiveTo();
        if (type == AssignmentType.TEMPORARY && effectiveTo == null) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "TEMPORARY assignment requires effectiveTo");
        }
        if (effectiveTo != null && !effectiveTo.isAfter(effectiveFrom)) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "effectiveTo must be strictly after effectiveFrom");
        }
        int sortOrder = input.sortOrder() == null ? defaultSortOrder : input.sortOrder();
        return new NormalizedAssignment(
                input.departmentId(),
                input.positionId(),
                type,
                input.reportingManagerId(),
                sortOrder,
                effectiveFrom,
                effectiveTo);
    }

    private void validateTargets(long tenantId, List<NormalizedAssignment> items) {
        Set<Long> departmentIds = new HashSet<>();
        Set<Long> positionIds = new HashSet<>();
        for (NormalizedAssignment item : items) {
            departmentIds.add(item.departmentId());
            if (item.positionId() != null) {
                positionIds.add(item.positionId());
            }
        }
        organizationTargetValidationPort.validateTargets(tenantId, departmentIds, positionIds);
    }

    private void applyDiff(
            long tenantId,
            long userId,
            List<NormalizedAssignment> desired,
            Instant now) {
        List<UserDepartmentAssignment> existingActive = userDepartmentRepository.listByUser(tenantId, userId, false, now);
        Map<String, UserDepartmentAssignment> existingByKey = new HashMap<>();
        for (UserDepartmentAssignment row : existingActive) {
            existingByKey.put(assignmentKey(row.departmentId(), row.positionId()), row);
        }

        Map<String, NormalizedAssignment> desiredByKey = new LinkedHashMap<>();
        for (NormalizedAssignment item : desired) {
            desiredByKey.put(assignmentKey(item.departmentId(), item.positionId()), item);
        }

        // Step 1: Atomically release any existing PRIMARY slot first if it is being revoked or demoted
        // so uk_user_dept_primary (tenant_id, user_id, primary_slot) never collides during switch.
        Map<Long, Long> versionOverrides = new HashMap<>();
        for (UserDepartmentAssignment existing : existingActive) {
            if (!existing.primary()) {
                continue;
            }
            String key = assignmentKey(existing.departmentId(), existing.positionId());
            NormalizedAssignment target = desiredByKey.get(key);
            if (target == null) {
                boolean released = userDepartmentRepository.releasePrimarySlot(
                        tenantId, userId, existing.id(), true, existing.version(), now);
                if (!released) {
                    throw UserAssignmentException.conflict(
                            UserAssignmentException.CODE_PRIMARY_CONFLICT,
                            "concurrent primary assignment update");
                }
                existingByKey.remove(key);
            } else if (target.assignmentType() != AssignmentType.PRIMARY) {
                boolean released = userDepartmentRepository.releasePrimarySlot(
                        tenantId, userId, existing.id(), false, existing.version(), now);
                if (!released) {
                    throw UserAssignmentException.conflict(
                            UserAssignmentException.CODE_PRIMARY_CONFLICT,
                            "concurrent primary assignment update");
                }
                versionOverrides.put(existing.id(), existing.version() + 1);
            }
        }

        // Step 2: Revoke all remaining removed active rows.
        for (Map.Entry<String, UserDepartmentAssignment> entry : existingByKey.entrySet()) {
            if (!desiredByKey.containsKey(entry.getKey())) {
                UserDepartmentAssignment removed = entry.getValue();
                long expectedVersion = versionOverrides.getOrDefault(removed.id(), removed.version());
                boolean revoked = userDepartmentRepository.revoke(
                        tenantId, userId, removed.id(), expectedVersion, now);
                if (!revoked) {
                    throw UserAssignmentException.conflict(
                            UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                            "concurrent assignment revocation conflict");
                }
            }
        }

        // Step 3: Upsert desired rows (update existing matching rows, insert new rows).
        for (Map.Entry<String, NormalizedAssignment> entry : desiredByKey.entrySet()) {
            NormalizedAssignment item = entry.getValue();
            UserDepartmentAssignment existing = existingByKey.get(entry.getKey());
            if (existing != null) {
                long expectedVersion = versionOverrides.getOrDefault(existing.id(), existing.version());
                UserDepartmentAssignment updated = new UserDepartmentAssignment(
                        existing.id(),
                        tenantId,
                        userId,
                        item.departmentId(),
                        item.positionId(),
                        item.assignmentType(),
                        item.assignmentType() == AssignmentType.PRIMARY,
                        item.reportingManagerId(),
                        item.sortOrder(),
                        AssignmentStatus.ACTIVE,
                        item.effectiveFrom(),
                        item.effectiveTo(),
                        expectedVersion + 1,
                        existing.createdAt(),
                        now);
                boolean ok = userDepartmentRepository.update(updated, expectedVersion, now);
                if (!ok) {
                    throw UserAssignmentException.conflict(
                            UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                            "concurrent assignment update conflict");
                }
            } else {
                UserDepartmentAssignment inserted = new UserDepartmentAssignment(
                        idGenerator.nextId(),
                        tenantId,
                        userId,
                        item.departmentId(),
                        item.positionId(),
                        item.assignmentType(),
                        item.assignmentType() == AssignmentType.PRIMARY,
                        item.reportingManagerId(),
                        item.sortOrder(),
                        AssignmentStatus.ACTIVE,
                        item.effectiveFrom(),
                        item.effectiveTo(),
                        0L,
                        now,
                        now);
                userDepartmentRepository.insert(inserted, now);
            }
        }
    }

    private User requireUser(long tenantId, long userId) {
        return userRepository.findById(tenantId, userId)
                .orElseThrow(() -> UserAssignmentException.notFound(
                        UserAssignmentException.CODE_USER_NOT_FOUND,
                        "user not found"));
    }

    private void recordAudit(
            long tenantId,
            Long operatorId,
            String action,
            long userId,
            Map<String, Object> details) {
        if (auditEventRecorder != null && operatorId != null && operatorId > 0) {
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    operatorId,
                    action,
                    "USER",
                    userId,
                    details,
                    null,
                    null));
        }
    }

    private static void requirePositiveIds(long tenantId, long userId) {
        if (tenantId <= 0 || userId <= 0) {
            throw UserAssignmentException.badRequest(
                    UserAssignmentException.CODE_INVALID_REQUEST,
                    "tenantId and userId must be positive");
        }
    }

    private static NormalizedAssignment findPrimary(List<NormalizedAssignment> items) {
        for (NormalizedAssignment item : items) {
            if (item.assignmentType() == AssignmentType.PRIMARY) {
                return item;
            }
        }
        return null;
    }

    private static String assignmentKey(long departmentId, Long positionId) {
        return departmentId + ":" + (positionId == null ? 0L : positionId);
    }

    private record NormalizedAssignment(
            long departmentId,
            Long positionId,
            AssignmentType assignmentType,
            Long reportingManagerId,
            int sortOrder,
            Instant effectiveFrom,
            Instant effectiveTo) {
    }
}
