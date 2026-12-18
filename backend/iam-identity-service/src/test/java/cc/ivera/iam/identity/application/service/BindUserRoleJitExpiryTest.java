package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.BindUserRoleCommand;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies DEF-176 ② JIT time-bounded role binding (expireTime persistence, validation, and audit).
 */
class BindUserRoleJitExpiryTest {

    private static final Instant NOW = Instant.parse("2026-12-16T00:00:00Z");

    private UserRoleRepository userRoleRepository;
    private UserRepository userRepository;
    private RoleRepository roleRepository;
    private AuditEventRecorder auditEventRecorder;
    private BindUserRoleUseCase useCase;

    @BeforeEach
    void setUp() {
        userRoleRepository = Mockito.mock(UserRoleRepository.class);
        userRepository = Mockito.mock(UserRepository.class);
        roleRepository = Mockito.mock(RoleRepository.class);
        auditEventRecorder = Mockito.mock(AuditEventRecorder.class);
        PositiveIdGenerator idGenerator = () -> 8888L;

        when(userRepository.findById(1001L, 2001L)).thenReturn(Optional.of(
                new User(2001L, 1001L, "alice", "Alice", null, null, null, null, UserStatus.ACTIVE, 1L, NOW, NOW)));
        when(roleRepository.findById(1001L, 3001L)).thenReturn(Optional.of(
                new Role(3001L, 1001L, "AUDITOR", "Auditor", null, 10, RoleStatus.ACTIVE, 1L, NOW, NOW)));
        when(userRoleRepository.findActive(1001L, 2001L, 3001L)).thenReturn(Optional.empty());

        useCase = new BindUserRoleUseCase(
                userRoleRepository,
                userRepository,
                roleRepository,
                idGenerator,
                Clock.fixed(NOW, ZoneOffset.UTC),
                null,
                10001L,
                auditEventRecorder);
    }

    @Test
    void bindsRoleWithFutureJitExpireTimeAndRecordsAudit() {
        Instant expireAt = NOW.plusSeconds(7200);
        useCase.bind(new BindUserRoleCommand(1001L, 2001L, 3001L, 0L, "req-jit-1", 9001L, expireAt));

        ArgumentCaptor<UserRole> roleCaptor = ArgumentCaptor.forClass(UserRole.class);
        verify(userRoleRepository).save(roleCaptor.capture());
        assertThat(roleCaptor.getValue().expireTime()).isEqualTo(expireAt);
        assertThat(roleCaptor.getValue().startTime()).isEqualTo(NOW);

        ArgumentCaptor<AuditEvent> auditCaptor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditEventRecorder).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().detail()).containsEntry("expireTime", expireAt.toString());
    }

    @Test
    void rejectsNonFutureExpireTime() {
        assertThatThrownBy(() -> useCase.bind(
                new BindUserRoleCommand(1001L, 2001L, 3001L, 0L, "req-jit-2", 9001L, NOW)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");

        assertThatThrownBy(() -> useCase.bind(
                new BindUserRoleCommand(1001L, 2001L, 3001L, 0L, "req-jit-3", 9001L, NOW.minusSeconds(60))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");
    }
}
