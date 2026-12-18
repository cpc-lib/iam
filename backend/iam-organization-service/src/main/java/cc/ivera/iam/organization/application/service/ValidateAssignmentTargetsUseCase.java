package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.organization.domain.model.OrganizationStatus;
import cc.ivera.iam.organization.domain.model.Position;
import cc.ivera.iam.organization.domain.model.PositionStatus;

import java.util.List;
import java.util.Objects;

/**
 * Validates that department and position IDs referenced by user assignments exist within the
 * given tenant and are currently {@code ACTIVE} (SPEC §2.2 invariant #4).
 */
public class ValidateAssignmentTargetsUseCase {

    private final OrganizationRepository organizationRepository;
    private final PositionRepository positionRepository;

    public ValidateAssignmentTargetsUseCase(
            OrganizationRepository organizationRepository,
            PositionRepository positionRepository) {
        this.organizationRepository = Objects.requireNonNull(organizationRepository, "organizationRepository must not be null");
        this.positionRepository = Objects.requireNonNull(positionRepository, "positionRepository must not be null");
    }

    public ValidationResult validate(long tenantId, List<Long> departmentIds, List<Long> positionIds) {
        if (tenantId <= 0) {
            return ValidationResult.invalid("tenantId must be positive");
        }
        if (departmentIds != null) {
            for (Long deptId : departmentIds) {
                if (deptId == null || deptId <= 0) {
                    return ValidationResult.invalid("departmentId must be positive");
                }
                Organization org = organizationRepository.findById(tenantId, deptId).orElse(null);
                if (org == null || org.status() != OrganizationStatus.ACTIVE) {
                    return ValidationResult.invalid("department " + deptId + " does not exist or is not ACTIVE");
                }
            }
        }
        if (positionIds != null) {
            for (Long posId : positionIds) {
                if (posId == null || posId <= 0) {
                    return ValidationResult.invalid("positionId must be positive");
                }
                Position position = positionRepository.findById(tenantId, posId).orElse(null);
                if (position == null || position.status() != PositionStatus.ACTIVE) {
                    return ValidationResult.invalid("position " + posId + " does not exist or is not ACTIVE");
                }
            }
        }
        return ValidationResult.ok();
    }

    public record ValidationResult(boolean valid, String reason) {
        public static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult invalid(String reason) {
            return new ValidationResult(false, reason);
        }
    }
}
