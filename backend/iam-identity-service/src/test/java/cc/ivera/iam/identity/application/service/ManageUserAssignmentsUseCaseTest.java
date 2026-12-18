package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.command.UserAssignmentInput;
import cc.ivera.iam.identity.application.port.out.OrganizationTargetValidationPort;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.AssignmentStatus;
import cc.ivera.iam.identity.domain.model.AssignmentType;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ManageUserAssignmentsUseCase} invariants (SPEC §2.2).
 */
class ManageUserAssignmentsUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private UserRepository userRepository;
    private UserDepartmentRepository userDepartmentRepository;
    private OrganizationTargetValidationPort targetValidationPort;
    private AuditEventRecorder auditEventRecorder;
    private AtomicLong idSeq;
    private ManageUserAssignmentsUseCase useCase;

    private User activeUser;

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        userDepartmentRepository = Mockito.mock(UserDepartmentRepository.class);
        targetValidationPort = Mockito.mock(OrganizationTargetValidationPort.class);
        auditEventRecorder = Mockito.mock(AuditEventRecorder.class);
        idSeq = new AtomicLong(9000L);
        useCase = new ManageUserAssignmentsUseCase(
                userRepository, userDepartmentRepository, targetValidationPort,
                idSeq::incrementAndGet, FIXED_CLOCK, auditEventRecorder);
        activeUser = new User(501L, 2001L, "alice", "Alice", "alice@acme.com", null,
                10L, 100L, UserStatus.ACTIVE, 3L, NOW.minusSeconds(3600), NOW.minusSeconds(3600));
        when(userRepository.findById(2001L, 501L)).thenReturn(Optional.of(activeUser));
    }

    @Test
    void replaceAssignmentsSwitchesPrimaryAtomicallyAndSyncsMirrorAndAudit() {
        UserDepartmentAssignment oldPrimary = new UserDepartmentAssignment(
                7001L, 2001L, 501L, 10L, 100L, AssignmentType.PRIMARY, true,
                null, 0, AssignmentStatus.ACTIVE, NOW.minusSeconds(1000), null, 1L, NOW, NOW);
        when(userDepartmentRepository.listByUser(2001L, 501L, false, NOW))
                .thenReturn(List.of(oldPrimary))
                .thenReturn(List.of(
                        new UserDepartmentAssignment(
                                9001L, 2001L, 501L, 20L, 200L, AssignmentType.PRIMARY, true,
                                null, 0, AssignmentStatus.ACTIVE, NOW, null, 0L, NOW, NOW),
                        new UserDepartmentAssignment(
                                7001L, 2001L, 501L, 10L, 100L, AssignmentType.SECONDARY, false,
                                null, 1, AssignmentStatus.ACTIVE, NOW, null, 2L, NOW, NOW)));
        when(userDepartmentRepository.releasePrimarySlot(2001L, 501L, 7001L, false, 1L, NOW)).thenReturn(true);
        when(userDepartmentRepository.update(any(), eq(2L), eq(NOW))).thenReturn(true);
        when(userRepository.syncPrimaryDepartmentMirror(2001L, 501L, 20L, 200L, 3L)).thenReturn(true);

        List<UserDepartmentAssignment> result = useCase.replaceAssignments(
                2001L, 501L, 3L,
                List.of(
                        new UserAssignmentInput(20L, 200L, AssignmentType.PRIMARY, null, 0, NOW, null),
                        new UserAssignmentInput(10L, 100L, AssignmentType.SECONDARY, null, 1, NOW, null)),
                888L);

        assertThat(result).hasSize(2);
        InOrder order = inOrder(userDepartmentRepository, userRepository);
        order.verify(userDepartmentRepository).releasePrimarySlot(2001L, 501L, 7001L, false, 1L, NOW);
        order.verify(userDepartmentRepository).insert(any(UserDepartmentAssignment.class), eq(NOW));
        order.verify(userRepository).syncPrimaryDepartmentMirror(2001L, 501L, 20L, 200L, 3L);
        verify(targetValidationPort).validateTargets(2001L, Set.of(10L, 20L), Set.of(100L, 200L));
        verify(auditEventRecorder).record(any(AuditEvent.class));
    }

    @Test
    void replaceAssignmentsRejectsMissingOrMultiplePrimary() {
        assertThatThrownBy(() -> useCase.replaceAssignments(
                2001L, 501L, 3L,
                List.of(new UserAssignmentInput(10L, 100L, AssignmentType.SECONDARY)),
                888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(400);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_PRIMARY_REQUIRED);
                });

        assertThatThrownBy(() -> useCase.replaceAssignments(
                2001L, 501L, 3L,
                List.of(
                        new UserAssignmentInput(10L, 100L, AssignmentType.PRIMARY),
                        new UserAssignmentInput(20L, 200L, AssignmentType.PRIMARY)),
                888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(400);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_PRIMARY_REQUIRED);
                });
    }

    @Test
    void replaceAssignmentsRejectsTemporaryWithoutExpiryOrInvalidRange() {
        assertThatThrownBy(() -> useCase.replaceAssignments(
                2001L, 501L, 3L,
                List.of(
                        new UserAssignmentInput(10L, 100L, AssignmentType.PRIMARY),
                        new UserAssignmentInput(20L, null, AssignmentType.TEMPORARY, null, 1, NOW, null)),
                888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(400);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_INVALID_REQUEST);
                });

        assertThatThrownBy(() -> useCase.replaceAssignments(
                2001L, 501L, 3L,
                List.of(
                        new UserAssignmentInput(10L, 100L, AssignmentType.PRIMARY),
                        new UserAssignmentInput(20L, null, AssignmentType.TEMPORARY, null, 1, NOW, NOW.minusSeconds(10))),
                888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> assertThat(((UserAssignmentException) ex).httpStatus()).isEqualTo(400));
    }

    @Test
    void addAssignmentEnforcesFirstPrimaryAndDuplicateAndTargetValidation() {
        when(userDepartmentRepository.listByUser(2001L, 501L, false, NOW)).thenReturn(List.of());
        assertThatThrownBy(() -> useCase.addAssignment(
                2001L, 501L, new UserAssignmentInput(10L, null, AssignmentType.SECONDARY), 888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(400);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_PRIMARY_REQUIRED);
                });

        doThrow(UserAssignmentException.unprocessable(UserAssignmentException.CODE_TARGET_INVALID, "inactive dept"))
                .when(targetValidationPort).validateTargets(2001L, Set.of(999L), Set.of());
        assertThatThrownBy(() -> useCase.addAssignment(
                2001L, 501L, new UserAssignmentInput(999L, null, AssignmentType.PRIMARY), 888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(422);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_TARGET_INVALID);
                });
    }

    @Test
    void removeAssignmentBlocksDeletingPrimaryWhileSecondaryRemains() {
        UserDepartmentAssignment primary = new UserDepartmentAssignment(
                7001L, 2001L, 501L, 10L, 100L, AssignmentType.PRIMARY, true,
                null, 0, AssignmentStatus.ACTIVE, NOW.minusSeconds(100), null, 1L, NOW, NOW);
        UserDepartmentAssignment secondary = new UserDepartmentAssignment(
                7002L, 2001L, 501L, 20L, 200L, AssignmentType.SECONDARY, false,
                null, 1, AssignmentStatus.ACTIVE, NOW.minusSeconds(100), null, 1L, NOW, NOW);

        when(userDepartmentRepository.findById(2001L, 501L, 7001L)).thenReturn(Optional.of(primary));
        when(userDepartmentRepository.listByUser(2001L, 501L, false, NOW)).thenReturn(List.of(primary, secondary));

        assertThatThrownBy(() -> useCase.removeAssignment(2001L, 501L, 7001L, 888L))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(409);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_PRIMARY_CONFLICT);
                });
        verify(userDepartmentRepository, never()).revoke(anyLong(), anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void setPrimaryAssignmentReleasesOldPrimaryBeforePromotingTarget() {
        UserDepartmentAssignment oldPrimary = new UserDepartmentAssignment(
                7001L, 2001L, 501L, 10L, 100L, AssignmentType.PRIMARY, true,
                null, 0, AssignmentStatus.ACTIVE, NOW.minusSeconds(100), null, 1L, NOW, NOW);
        UserDepartmentAssignment secondary = new UserDepartmentAssignment(
                7002L, 2001L, 501L, 20L, 200L, AssignmentType.SECONDARY, false,
                null, 1, AssignmentStatus.ACTIVE, NOW.minusSeconds(100), null, 1L, NOW, NOW);

        when(userDepartmentRepository.findById(2001L, 501L, 7002L)).thenReturn(Optional.of(secondary));
        when(userDepartmentRepository.listByUser(2001L, 501L, false, NOW))
                .thenReturn(List.of(oldPrimary, secondary))
                .thenReturn(List.of(secondary));
        when(userDepartmentRepository.releasePrimarySlot(2001L, 501L, 7001L, true, 1L, NOW)).thenReturn(true);
        when(userDepartmentRepository.promoteToPrimary(2001L, 501L, 7002L, 1L, NOW)).thenReturn(true);

        useCase.setPrimaryAssignment(2001L, 501L, 7002L, true, 888L);

        InOrder order = inOrder(userDepartmentRepository, userRepository);
        order.verify(userDepartmentRepository).releasePrimarySlot(2001L, 501L, 7001L, true, 1L, NOW);
        order.verify(userDepartmentRepository).promoteToPrimary(2001L, 501L, 7002L, 1L, NOW);
        order.verify(userRepository).syncPrimaryDepartmentMirror(2001L, 501L, 20L, 200L, null);
    }

    @Test
    void resolveMutualExclusiveInputRejectsBothScalarAndStructuredAssignments() {
        assertThatThrownBy(() -> ManageUserAssignmentsUseCase.resolveMutualExclusiveInput(
                10L, null, List.of(new UserAssignmentInput(10L, null, AssignmentType.PRIMARY))))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(400);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_INVALID_REQUEST);
                });
    }
}
