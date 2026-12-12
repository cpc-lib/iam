package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.organization.domain.model.Position;
import cc.ivera.iam.organization.domain.model.PositionStatus;

import java.util.Objects;

public class DisablePositionUseCase {

    private final PositionRepository positionRepository;

    public DisablePositionUseCase(PositionRepository positionRepository) {
        this.positionRepository = Objects.requireNonNull(positionRepository);
    }

    public Position disable(long tenantId, long positionId, long expectedVersion) {
        Position existing = positionRepository.findById(tenantId, positionId)
                .orElseThrow(() -> new IllegalArgumentException("position not found"));

        if (existing.version() != expectedVersion) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: position version mismatch");
        }

        boolean ok = positionRepository.updateStatus(tenantId, positionId, PositionStatus.DISABLED, expectedVersion);
        if (!ok) {
            throw new IllegalStateException("failed to disable position");
        }

        return positionRepository.findById(tenantId, positionId)
                .orElseThrow(() -> new IllegalStateException("disabled position could not be reloaded"));
    }
}
