package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.command.UpdateUserCommand;
import cc.ivera.iam.identity.application.command.UserAssignmentInput;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.User;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class UpdateUserUseCase {

    private final UserRepository userRepository;
    private final ManageUserAssignmentsUseCase manageUserAssignmentsUseCase;
    private final Clock clock;

    public UpdateUserUseCase(UserRepository userRepository) {
        this(userRepository, null, Clock.systemUTC());
    }

    public UpdateUserUseCase(
            UserRepository userRepository,
            ManageUserAssignmentsUseCase manageUserAssignmentsUseCase,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.manageUserAssignmentsUseCase = manageUserAssignmentsUseCase;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public User update(UpdateUserCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        User existing = userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalArgumentException("user not found"));

        if (existing.version() != command.expectedVersion()) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: user version mismatch");
        }

        List<UserAssignmentInput> resolvedAssignments = ManageUserAssignmentsUseCase.resolveMutualExclusiveInput(
                command.departmentId(), command.positionId(), command.assignments());

        Long mirrorDepartmentId = existing.departmentId();
        Long mirrorPositionId = existing.positionId();
        if (resolvedAssignments != null) {
            if (manageUserAssignmentsUseCase != null) {
                Instant now = clock.instant();
                var mirror = manageUserAssignmentsUseCase.applyValidatedAssignments(
                        command.tenantId(), command.userId(), resolvedAssignments, now);
                mirrorDepartmentId = mirror.departmentId();
                mirrorPositionId = mirror.positionId();
            } else {
                mirrorDepartmentId = command.departmentId();
                mirrorPositionId = command.positionId();
            }
        }

        boolean ok = userRepository.updateUser(
                command.tenantId(),
                command.userId(),
                command.displayName(),
                command.email(),
                command.phone(),
                mirrorDepartmentId,
                mirrorPositionId,
                command.expectedVersion());
        if (!ok) {
            throw new IllegalStateException("failed to update user");
        }

        return userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalStateException("updated user could not be reloaded"));
    }
}
