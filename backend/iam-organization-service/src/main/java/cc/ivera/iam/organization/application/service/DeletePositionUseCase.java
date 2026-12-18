package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.organization.domain.model.Position;

import java.util.Objects;

public class DeletePositionUseCase {

    private final PositionRepository positionRepository;
    private final DepartmentMemberDirectoryPort memberDirectoryPort;

    public DeletePositionUseCase(PositionRepository positionRepository) {
        this(positionRepository, null);
    }

    public DeletePositionUseCase(
            PositionRepository positionRepository,
            DepartmentMemberDirectoryPort memberDirectoryPort) {
        this.positionRepository = Objects.requireNonNull(positionRepository);
        this.memberDirectoryPort = memberDirectoryPort;
    }

    public void delete(long tenantId, long positionId, long expectedVersion) {
        Position existing = positionRepository.findById(tenantId, positionId)
                .orElseThrow(() -> new IllegalArgumentException("position not found"));

        if (existing.version() != expectedVersion) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: position version mismatch");
        }

        if (memberDirectoryPort != null && memberDirectoryPort.countPositionAssignments(tenantId, positionId) > 0) {
            throw new IllegalStateException("IAM_POSITION_IN_USE: cannot delete position assigned to active user(s)");
        }

        boolean ok = positionRepository.delete(tenantId, positionId, expectedVersion);
        if (!ok) {
            throw new IllegalStateException("failed to delete position");
        }
    }
}
