package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.organization.domain.model.OrganizationStatus;
import cc.ivera.iam.organization.domain.model.Position;
import cc.ivera.iam.organization.domain.model.PositionStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests SPEC §3.3 position in-use anti-delete protection and SPEC §2.2 remote target validation.
 */
class PositionAndTargetValidationUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    @Test
    void deletePositionBlocksWhenAssignedInAnyDepartmentAndSucceedsWhenUnused() {
        PositionRepository positionRepo = Mockito.mock(PositionRepository.class);
        DepartmentMemberDirectoryPort directoryPort = Mockito.mock(DepartmentMemberDirectoryPort.class);
        DeletePositionUseCase useCase = new DeletePositionUseCase(positionRepo, directoryPort);

        Position pos = new Position(301L, 1001L, "TECH_LEAD", "Tech Lead", 10L, 1, null,
                PositionStatus.ACTIVE, 2L, NOW, NOW);
        when(positionRepo.findById(1001L, 301L)).thenReturn(Optional.of(pos));
        when(directoryPort.countPositionAssignments(1001L, 301L)).thenReturn(2);

        assertThatThrownBy(() -> useCase.delete(1001L, 301L, 2L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IAM_POSITION_IN_USE");
        verify(positionRepo, never()).delete(1001L, 301L, 2L);

        when(directoryPort.countPositionAssignments(1001L, 301L)).thenReturn(0);
        when(positionRepo.delete(1001L, 301L, 2L)).thenReturn(true);
        useCase.delete(1001L, 301L, 2L);
        verify(positionRepo).delete(1001L, 301L, 2L);
    }

    @Test
    void validateAssignmentTargetsRequiresActiveDepartmentsAndPositions() {
        OrganizationRepository orgRepo = Mockito.mock(OrganizationRepository.class);
        PositionRepository posRepo = Mockito.mock(PositionRepository.class);
        ValidateAssignmentTargetsUseCase useCase = new ValidateAssignmentTargetsUseCase(orgRepo, posRepo);

        when(orgRepo.findById(1001L, 10L)).thenReturn(Optional.of(
                new Organization(10L, 1001L, "ENG", "Engineering", null, null, "/10/", 1,
                        OrganizationStatus.ACTIVE, 1L, NOW, NOW)));
        when(orgRepo.findById(1001L, 11L)).thenReturn(Optional.of(
                new Organization(11L, 1001L, "OLD", "Disabled Dept", null, null, "/11/", 1,
                        OrganizationStatus.DISABLED, 1L, NOW, NOW)));
        when(posRepo.findById(1001L, 301L)).thenReturn(Optional.of(
                new Position(301L, 1001L, "DEV", "Developer", 10L, 1, null,
                        PositionStatus.ACTIVE, 1L, NOW, NOW)));

        assertThat(useCase.validate(1001L, List.of(10L), List.of(301L)).valid()).isTrue();
        assertThat(useCase.validate(1001L, List.of(10L, 11L), List.of(301L)).valid()).isFalse();
        assertThat(useCase.validate(1001L, List.of(10L), List.of(999L)).valid()).isFalse();
    }
}
